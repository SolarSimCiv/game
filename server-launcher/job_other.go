//go:build !windows

package main

// The Windows-only job object protects the Java child from orphaning.
// On Linux AMP tracks Java directly, and the self-contained wrapper still waits.
func attachChildToJob(_ int) (func(), error) {
    return func(){}, nil
}
