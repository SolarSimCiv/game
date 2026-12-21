package net.notaglitch.SolarSim.mods;

import net.notaglitch.solarsim.sandbox.SandboxPolicy;

import java.net.URL;
import java.net.URLClassLoader;
import java.util.Set;

/**
 * Isolated allowlisting {@link URLClassLoader} for JVM (Desktop &amp; Dedicated Server) mods.
 * Layer 2 of the anti-RCE sandbox: enforces {@link SandboxPolicy} on every parent delegation lookup.
 */
public final class JvmModClassLoader extends URLClassLoader {
    private final Set<String> ownClasses;

    public JvmModClassLoader(URL[] urls, ClassLoader parent, Set<String> ownClasses) {
        super(urls, parent);
        this.ownClasses = ownClasses;
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        synchronized (this) {
            Class<?> existing = findLoadedClass(name);
            if (existing != null) {
                if (resolve) resolveClass(existing);
                return existing;
            }
            // Prefer loading mod's own classes directly from its archive
            String internal = name.replace('.', '/');
            if (ownClasses.contains(internal)) {
                Class<?> loaded = findClass(name);
                if (resolve) resolveClass(loaded);
                return loaded;
            }
            // Enforce strict default-deny allowlist before delegating to parent JVM ClassLoader
            if (!SandboxPolicy.isRuntimeDelegationAllowed(name)) {
                throw new ClassNotFoundException("Blocked by SolarSim sandbox: " + name
                        + " (" + SandboxPolicy.replacementHint(name) + ")");
            }
            return super.loadClass(name, resolve);
        }
    }

    /** Minimal allowlisting parent ClassLoader suitable for Android DEX ClassLoader delegation too. */
    public static final class SandboxParentClassLoader extends ClassLoader {
        public SandboxParentClassLoader(ClassLoader delegate) {
            super(delegate);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!SandboxPolicy.isRuntimeDelegationAllowed(name)) {
                throw new ClassNotFoundException("Blocked by SolarSim sandbox: " + name);
            }
            return super.loadClass(name, resolve);
        }
    }
}
