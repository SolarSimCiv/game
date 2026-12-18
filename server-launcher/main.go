// SolarSimServer.exe embeds the dedicated server JAR and a minimal Java runtime.
// The launcher is a self-contained console program: no external Java installation is needed.
package main

import (
	"archive/zip"
	"bytes"
	"crypto/sha256"
	_ "embed"
	"errors"
	"fmt"
	"io"
	"os"
	"os/exec"
	"path"
	"path/filepath"
	"runtime"
	"strings"
)

// payload.zip is created by the Windows CI job; it contains SolarSimServer.jar
// and runtime/bin/java.exe plus the rest of a Windows jlink runtime.
//go:embed payload.zip
var payload []byte

func main() {
	os.Exit(run(os.Args[1:]))
}

func run(args []string) int {
	dir, err := ensureRuntime()
	if err != nil {
		fmt.Fprintln(os.Stderr, "SolarSimServer launcher:", err)
		return 1
	}

	java := "java"
	if runtime.GOOS == "windows" {
		java = "java.exe"
	}
	javaPath := filepath.Join(dir, "runtime", "bin", java)
	jarPath := filepath.Join(dir, "SolarSimServer.jar")
	arguments := append([]string{"-Djava.awt.headless=true", "-Xmx1g", "-jar", jarPath}, args...)
	cmd := exec.Command(javaPath, arguments...)
	// Keep the user's working directory: settings.yml and relative --data paths
	// belong to the directory where the server was launched, not the cache.
	cmd.Stdin = os.Stdin
	cmd.Stdout = os.Stdout
	cmd.Stderr = os.Stderr
	if err := cmd.Start(); err != nil {
		fmt.Fprintln(os.Stderr, "SolarSimServer launcher: unable to start server:", err)
		return 1
	}
	// Keep Java in a Windows job owned by the launcher. AMP's Kill action can
	// terminate the launcher without leaving the actual Java server running.
	releaseJob, err := attachChildToJob(cmd.Process.Pid)
	if err != nil {
		fmt.Fprintln(os.Stderr, "SolarSimServer launcher: cannot supervise Java:", err)
		_ = cmd.Process.Kill()
		_ = cmd.Wait()
		return 1
	}
	defer releaseJob()
	if err := cmd.Wait(); err != nil {
		var exitErr *exec.ExitError
		if errors.As(err, &exitErr) {
			return exitErr.ExitCode()
		}
		fmt.Fprintln(os.Stderr, "SolarSimServer launcher: unable to wait for server:", err)
		return 1
	}
	return 0
}

func expectedPaths(root string) (string, string, string) {
	java := "java"
	if runtime.GOOS == "windows" {
		java = "java.exe"
	}
	return filepath.Join(root, "runtime", "bin", java),
		filepath.Join(root, "SolarSimServer.jar"),
		filepath.Join(root, ".complete")
}

func validRuntime(root, digest string) bool {
	java, jar, marker := expectedPaths(root)
	value, err := os.ReadFile(marker)
	if err != nil || strings.TrimSpace(string(value)) != digest {
		return false
	}
	for _, file := range []string{java, jar} {
		info, err := os.Stat(file)
		if err != nil || !info.Mode().IsRegular() || info.Size() == 0 {
			return false
		}
	}
	return true
}

func ensureRuntime() (string, error) {
	digest := fmt.Sprintf("%x", sha256.Sum256(payload))
	userCache, err := os.UserCacheDir()
	if err != nil {
		return "", fmt.Errorf("cannot find per-user cache directory: %w", err)
	}
	parent := filepath.Join(userCache, "SolarSimCiv", "DedicatedServer")
	target := filepath.Join(parent, "runtime-"+digest[:32])
	if validRuntime(target, digest) {
		return target, nil
	}
	if err := os.MkdirAll(parent, 0700); err != nil {
		return "", fmt.Errorf("cannot create runtime cache: %w", err)
	}
	// Each extraction uses an independent staging directory so two servers can
	// launch at once without seeing a partially extracted Java runtime.
	stage, err := os.MkdirTemp(parent, ".unpacking-")
	if err != nil {
		return "", fmt.Errorf("cannot create temporary runtime directory: %w", err)
	}
	defer os.RemoveAll(stage)
	if err := unpack(stage); err != nil {
		return "", fmt.Errorf("cannot extract embedded Java runtime: %w", err)
	}
	java, jar, marker := expectedPaths(stage)
	for _, file := range []string{java, jar} {
		info, err := os.Stat(file)
		if err != nil || !info.Mode().IsRegular() || info.Size() == 0 {
			return "", fmt.Errorf("embedded payload is missing %s", file)
		}
	}
	if err := os.WriteFile(marker, []byte(digest+"\n"), 0600); err != nil {
		return "", fmt.Errorf("cannot finalize runtime cache: %w", err)
	}
	if err := os.Rename(stage, target); err != nil {
		// If a parallel launch completed first, use that installation.
		if !validRuntime(target, digest) {
			return "", fmt.Errorf("cannot activate runtime cache (%w); remove %s if it is corrupted", err, target)
		}
	}
	return target, nil
}

func unpack(dest string) error {
	reader, err := zip.NewReader(bytes.NewReader(payload), int64(len(payload)))
	if err != nil {
		return err
	}
	for _, file := range reader.File {
		// PowerShell/Windows ZIP writers sometimes store backslash separators.
		name := strings.ReplaceAll(file.Name, "\\", "/")
		clean := path.Clean(name)
		if name == "" || clean == "." || strings.HasPrefix(clean, "../") ||
			strings.HasPrefix(name, "/") || strings.Contains(clean, ":") ||
			file.Mode()&os.ModeSymlink != 0 {
			return fmt.Errorf("invalid payload entry %q", file.Name)
		}
		relative := filepath.FromSlash(clean)
		full := filepath.Join(dest, relative)
		relCheck, err := filepath.Rel(dest, full)
		if err != nil || relCheck == ".." || strings.HasPrefix(relCheck, ".."+string(os.PathSeparator)) {
			return fmt.Errorf("payload entry escapes cache %q", file.Name)
		}
		if file.FileInfo().IsDir() {
			if err := os.MkdirAll(full, 0700); err != nil {
				return err
			}
			continue
		}
		if file.UncompressedSize64 > 1024*1024*1024 {
			return fmt.Errorf("unreasonably large payload entry %q", file.Name)
		}
		if err := os.MkdirAll(filepath.Dir(full), 0700); err != nil {
			return err
		}
		in, err := file.Open()
		if err != nil {
			return err
		}
		out, err := os.OpenFile(full, os.O_CREATE|os.O_EXCL|os.O_WRONLY, 0600)
		if err != nil {
			in.Close()
			return err
		}
		copied, copyErr := io.Copy(out, in)
		closeErr := out.Close()
		in.Close()
		if copyErr != nil {
			return copyErr
		}
		if closeErr != nil {
			return closeErr
		}
		if uint64(copied) != file.UncompressedSize64 {
			return fmt.Errorf("payload entry size mismatch %q", file.Name)
		}
		// Preserve executable mode on Unix; Windows does not require this bit.
		if runtime.GOOS != "windows" && file.Mode().Perm()&0111 != 0 {
			if err := os.Chmod(full, 0700); err != nil {
				return err
			}
		}
	}
	return nil
}
