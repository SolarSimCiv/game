//go:build windows

package main

import (
    "fmt"
    "syscall"
    "unsafe"
)

const jobObjectExtendedLimitInformationClass = 9
const jobObjectLimitKillOnJobClose = 0x00002000
const processSetQuota = 0x0100
const processTerminate = 0x0001

type jobBasicLimitInformation struct {
    PerProcessUserTimeLimit int64
    PerJobUserTimeLimit int64
    LimitFlags uint32
    MinimumWorkingSetSize uintptr
    MaximumWorkingSetSize uintptr
    ActiveProcessLimit uint32
    Affinity uintptr
    PriorityClass uint32
    SchedulingClass uint32
}

type jobIoCounters struct {
    ReadOperationCount uint64
    WriteOperationCount uint64
    OtherOperationCount uint64
    ReadTransferCount uint64
    WriteTransferCount uint64
    OtherTransferCount uint64
}

type jobExtendedLimitInformation struct {
    BasicLimitInformation jobBasicLimitInformation
    IoInfo jobIoCounters
    ProcessMemoryLimit uintptr
    JobMemoryLimit uintptr
    PeakProcessMemoryUsed uintptr
    PeakJobMemoryUsed uintptr
}

var kernel32 = syscall.NewLazyDLL("kernel32.dll")
var createJobObject = kernel32.NewProc("CreateJobObjectW")
var setInformationJobObject = kernel32.NewProc("SetInformationJobObject")
var assignProcessToJobObject = kernel32.NewProc("AssignProcessToJobObject")

// The only open handle to this job is owned by the native launcher.
// AMP's hard kill closes it, and Windows then terminates the Java child.
func attachChildToJob(pid int) (func(), error) {
    job, _, callError := createJobObject.Call(0, 0)
    if job == 0 {
        return nil, fmt.Errorf("CreateJobObjectW: %v", callError)
    }
    fail := func(err error) (func(), error) {
        _ = syscall.CloseHandle(syscall.Handle(job))
        return nil, err
    }

    var limits jobExtendedLimitInformation
    limits.BasicLimitInformation.LimitFlags = jobObjectLimitKillOnJobClose
    ok, _, callError := setInformationJobObject.Call(
        job,
        uintptr(jobObjectExtendedLimitInformationClass),
        uintptr(unsafe.Pointer(&limits)),
        unsafe.Sizeof(limits),
    )
    if ok == 0 {
        return fail(fmt.Errorf("SetInformationJobObject: %v", callError))
    }

    process, err := syscall.OpenProcess(processSetQuota|processTerminate, false, uint32(pid))
    if err != nil {
        return fail(fmt.Errorf("OpenProcess: %w", err))
    }
    defer syscall.CloseHandle(process)
    ok, _, callError = assignProcessToJobObject.Call(job, uintptr(process))
    if ok == 0 {
        return fail(fmt.Errorf("AssignProcessToJobObject: %v", callError))
    }
    return func() { _ = syscall.CloseHandle(syscall.Handle(job)) }, nil
}
