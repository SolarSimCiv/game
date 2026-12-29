// One file to hand around: unpacks the app beside the user's other app data the first time, then starts it.
using System;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Windows.Forms;

[assembly: AssemblyTitle("SolarSim People")]
[assembly: AssemblyProduct("SolarSim People")]
[assembly: AssemblyCompany("Not a Glitch Studios")]
[assembly: AssemblyVersion("1.0.0.0")]

static class Single {
    [STAThread] static int Main() {
        try {
            Assembly me = Assembly.GetExecutingAssembly();
            string root = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "SolarSimPeople");
            string app = Path.Combine(root, "app-" + me.ManifestModule.ModuleVersionId.ToString("N"));
            string exe = Path.Combine(app, "SolarSim People", "SolarSim People.exe");
            if (!File.Exists(exe)) {
                Directory.CreateDirectory(root);
                string part = Path.Combine(root, "part-" + Guid.NewGuid().ToString("N"));
                using (Stream s = me.GetManifestResourceStream("app.zip")) using (ZipArchive z = new ZipArchive(s)) z.ExtractToDirectory(part);
                if (Directory.Exists(app)) Directory.Delete(app, true); // half of an earlier try
                Directory.Move(part, app);
                foreach (string old in Directory.GetDirectories(root, "app-*")) if (old != app) try { Directory.Delete(old, true); } catch { } // earlier versions, unless one is open
            }
            Process.Start(new ProcessStartInfo(exe) { UseShellExecute = false, WorkingDirectory = Path.GetDirectoryName(exe) });
            return 0;
        } catch (Exception e) {
            MessageBox.Show("SolarSim People could not start:\n" + e.Message, "SolarSim People");
            return 1;
        }
    }
}
