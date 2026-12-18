using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Reflection;
using System.Text.RegularExpressions;
using System.Windows.Forms;
using Microsoft.Win32;

// MobiXournal Setup: the executable a reader runs. It embeds the per-user MSI and decides the action
// from what Windows has installed: a standalone MSI from an earlier build or a previous run of this
// setup. The MSI keeps the feature tree, the licence, CloseApplication and the file associations.
// All UI strings are English, and the legacy MSI entry is detected from the Uninstall registry keys.
internal sealed class InstalledProduct
{
    public string Version;
    public string ProductCode;
    public string UninstallExe;
}

internal static class Program
{
    private const string AppName = "MobiXournal";
    private const string MsiResource = "MobiXournal.msi";

    [STAThread]
    private static int Main(string[] args)
    {
        bool silent = false;
        string statusFile = null;
        foreach (string arg in args)
        {
            string a = arg.ToLowerInvariant();
            if (a == "/silent" || a == "--silent") silent = true;
            else if (a.StartsWith("/status:")) statusFile = arg.Substring("/status:".Length).Trim('"');
        }

        List<InstalledProduct> products = Detect();
        string installed = HighestVersion(products);

        if (statusFile != null)
        {
            WriteStatus(statusFile, products, installed);
            return 0;
        }

        if (silent)
        {
            if (installed != null && CompareVersions(BuildInfo.Version, installed) < 0) return 2;
            string msi = ExtractMsi();
            return RunProcess("msiexec.exe", InstallerArguments(msi, installed != null, true));
        }

        Application.EnableVisualStyles();
        Application.SetCompatibleTextRenderingDefault(false);
        Application.Run(new SetupForm(products, installed));
        return 0;
    }

    // --- detection ------------------------------------------------------------------------------

    internal static List<InstalledProduct> Detect()
    {
        List<InstalledProduct> found = new List<InstalledProduct>();
        string[] subKeys =
        {
            @"Software\Microsoft\Windows\CurrentVersion\Uninstall",
            @"Software\WOW6432Node\Microsoft\Windows\CurrentVersion\Uninstall",
        };
        RegistryKey[] hives = { Registry.CurrentUser, Registry.LocalMachine };
        foreach (RegistryKey hive in hives)
        {
            foreach (string subKey in subKeys)
            {
                using (RegistryKey root = hive.OpenSubKey(subKey))
                {
                    if (root == null) continue;
                    foreach (string name in root.GetSubKeyNames())
                    {
                        using (RegistryKey item = root.OpenSubKey(name))
                        {
                            if (item == null) continue;
                            string display = item.GetValue("DisplayName") as string;
                            if (display != AppName) continue;
                            string version = (item.GetValue("DisplayVersion") as string) ?? "0.0.0";
                            string uninstall = (item.GetValue("UninstallString") as string) ?? "";
                            InstalledProduct product = new InstalledProduct();
                            product.Version = version;
                            Match code = Regex.Match(uninstall, @"\{[0-9A-Fa-f\-]{36}\}");
                            if (code.Success && uninstall.IndexOf("msi", StringComparison.OrdinalIgnoreCase) >= 0)
                            {
                                product.ProductCode = code.Value;
                                if (ContainsProduct(found, product.ProductCode)) continue;
                            }
                            else
                            {
                                string exe = uninstall.Trim();
                                if (exe.StartsWith("\""))
                                {
                                    int end = exe.IndexOf('"', 1);
                                    if (end > 1) exe = exe.Substring(1, end - 1);
                                }
                                else
                                {
                                    int space = exe.IndexOf(' ');
                                    if (space > 0) exe = exe.Substring(0, space);
                                }
                                if (exe.Length == 0) continue;
                                product.UninstallExe = exe;
                                if (ContainsExe(found, exe)) continue;
                            }
                            found.Add(product);
                        }
                    }
                }
            }
        }
        return found;
    }

    private static bool ContainsProduct(List<InstalledProduct> list, string code)
    {
        foreach (InstalledProduct p in list) if (p.ProductCode == code) return true;
        return false;
    }

    private static bool ContainsExe(List<InstalledProduct> list, string exe)
    {
        foreach (InstalledProduct p in list) if (p.UninstallExe != null && p.UninstallExe.Equals(exe, StringComparison.OrdinalIgnoreCase)) return true;
        return false;
    }

    internal static string HighestVersion(List<InstalledProduct> products)
    {
        string highest = null;
        foreach (InstalledProduct p in products)
        {
            if (highest == null || CompareVersions(p.Version, highest) > 0) highest = p.Version;
        }
        return highest;
    }

    internal static int CompareVersions(string a, string b)
    {
        int[] left = ParseVersion(a);
        int[] right = ParseVersion(b);
        for (int i = 0; i < 3; i++)
        {
            if (left[i] != right[i]) return left[i] < right[i] ? -1 : 1;
        }
        return 0;
    }

    private static int[] ParseVersion(string text)
    {
        int[] parts = new int[3];
        if (text == null) return parts;
        string[] split = text.Trim().Split('.');
        for (int i = 0; i < 3 && i < split.Length; i++)
        {
            int value;
            int.TryParse(split[i], out value);
            parts[i] = value;
        }
        return parts;
    }

    // --- installer options ----------------------------------------------------------------------

    private static bool AssociationsInstalled()
    {
        using (RegistryKey key = Registry.CurrentUser.OpenSubKey(@"Software\Classes\MobiXournal.mobix"))
        {
            return key != null;
        }
    }

    private static bool DesktopShortcutInstalled()
    {
        using (RegistryKey key = Registry.CurrentUser.OpenSubKey(@"Software\MobiXournal"))
        {
            if (key == null) return false;
            object value = key.GetValue("desktopShortcut");
            if (value is int) return (int)value == 1;
            return false;
        }
    }

    // Preserve the reader's earlier association and shortcut choices by seeding the feature tree.
    private static string FeatureArguments()
    {
        bool associations = AssociationsInstalled();
        bool shortcut = DesktopShortcutInstalled();
        string add = "MainFeature";
        string remove = "";
        if (associations) add += ",FileAssociations"; else remove += ",FileAssociations";
        if (shortcut) add += ",DesktopShortcut"; else remove += ",DesktopShortcut";
        string args = " ADDLOCAL=" + add;
        if (remove.Length > 0) args += " REMOVE=" + remove.Substring(1);
        return args;
    }

    internal static string InstallerArguments(string msiPath, bool preserveOptions, bool silent)
    {
        string args = "/i \"" + msiPath + "\"";
        if (silent) args += " /qn /norestart";
        if (preserveOptions) args += FeatureArguments();
        return args;
    }

    // The MSI stays at a stable path under %LOCALAPPDATA%\MobiXournal\Setup: Windows Installer records
    // this file as the product's source, and Repair / maintenance resolves it again later. A random temp
    // name that was deleted after install made Repair fail with 1603 (SECUREREPAIR could not find it).
    internal static string ExtractMsi()
    {
        string folder = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), AppName, "Setup");
        Directory.CreateDirectory(folder);
        string path = Path.Combine(folder, AppName + "-" + BuildInfo.Version + ".msi");
        using (Stream input = Assembly.GetExecutingAssembly().GetManifestResourceStream(MsiResource))
        {
            if (input == null) throw new InvalidOperationException("The embedded installer is missing.");
            if (File.Exists(path) && new FileInfo(path).Length == input.Length) return path;
            string staging = path + ".writing";
            using (FileStream output = File.Create(staging))
            {
                input.CopyTo(output);
            }
            if (File.Exists(path)) File.Delete(path);
            File.Move(staging, path);
        }
        return path;
    }

    internal static int RunProcess(string file, string arguments)
    {
        ProcessStartInfo info = new ProcessStartInfo(file, arguments);
        info.UseShellExecute = false;
        using (Process process = Process.Start(info))
        {
            process.WaitForExit();
            return process.ExitCode;
        }
    }

    private static void WriteStatus(string path, List<InstalledProduct> products, string installed)
    {
        string action;
        if (installed == null) action = "install";
        else
        {
            int cmp = CompareVersions(BuildInfo.Version, installed);
            action = cmp > 0 ? "update" : (cmp == 0 ? "repair" : "newer");
        }
        List<string> lines = new List<string>();
        lines.Add("setup=" + BuildInfo.Version);
        lines.Add("installed=" + (installed ?? "none"));
        lines.Add("action=" + action);
        lines.Add("count=" + products.Count);
        foreach (InstalledProduct p in products)
        {
            lines.Add("product=" + (p.ProductCode ?? "") + "|" + p.Version + "|" + (p.UninstallExe ?? ""));
        }
        File.WriteAllLines(path, lines.ToArray());
    }

    internal static void ShowFailure(int code)
    {
        if (code == 0 || code == 3010 || code == 1641 || code == 1602) return;
        MessageBox.Show("The installer stopped with error code " + code + ".",
            AppName + " Setup", MessageBoxButtons.OK, MessageBoxIcon.Error);
    }
}

internal sealed class SetupForm : Form
{
    private const string AppName = "MobiXournal";
    private readonly List<InstalledProduct> products;
    private readonly string installed;
    private readonly Button primary = new Button();
    private readonly Button uninstall = new Button();
    private readonly Button close = new Button();

    public SetupForm(List<InstalledProduct> products, string installed)
    {
        this.products = products;
        this.installed = installed;
        Text = AppName + " Setup";
        FormBorderStyle = FormBorderStyle.FixedDialog;
        MaximizeBox = false;
        MinimizeBox = false;
        StartPosition = FormStartPosition.CenterScreen;
        ClientSize = new Size(460, 248);
        BackColor = Color.White;
        Font = new Font("Segoe UI", 9F);

        Label heading = new Label();
        heading.Text = AppName;
        heading.Font = new Font("Segoe UI", 16F, FontStyle.Bold);
        heading.AutoSize = true;
        heading.Location = new Point(24, 20);

        Label version = new Label();
        version.Text = "Setup " + BuildInfo.Version;
        version.ForeColor = Color.FromArgb(90, 90, 90);
        version.AutoSize = true;
        version.Location = new Point(26, 54);

        bool newerInstalled = installed != null && Program.CompareVersions(BuildInfo.Version, installed) < 0;
        int compare = installed == null ? 0 : Program.CompareVersions(BuildInfo.Version, installed);

        Label status = new Label();
        status.Font = new Font("Segoe UI", 11F, FontStyle.Bold);
        status.AutoSize = false;
        status.Location = new Point(24, 92);
        status.Size = new Size(412, 26);

        Label detail = new Label();
        detail.AutoSize = false;
        detail.Location = new Point(24, 122);
        detail.Size = new Size(412, 64);

        if (installed == null)
        {
            status.Text = AppName + " is not installed on this PC.";
            detail.Text = "This setup installs " + AppName + " " + BuildInfo.Version +
                " for your user account. It does not need administrator rights.";
            primary.Text = "Install";
        }
        else
        {
            status.Text = AppName + " " + installed + " is installed.";
            if (newerInstalled)
            {
                detail.Text = "This setup is for version " + BuildInfo.Version +
                    ", which is older. A newer version is already installed. You can uninstall it, or close this window.";
            }
            else if (compare > 0)
            {
                primary.Text = "Update to " + BuildInfo.Version;
                detail.Text = "Update to version " + BuildInfo.Version +
                    ", or uninstall " + AppName + ". Settings and notebooks are kept.";
            }
            else
            {
                primary.Text = "Repair";
                detail.Text = "Repair " + AppName + " " + BuildInfo.Version +
                    ", or uninstall it. Settings and notebooks are kept.";
            }
            uninstall.Text = "Uninstall";
        }

        close.Text = "Close";
        ConfigureButton(primary, 80, 140);
        ConfigureButton(uninstall, 228, 110);
        ConfigureButton(close, 346, 90);
        primary.Visible = !newerInstalled;
        uninstall.Visible = installed != null;
        primary.Click += delegate { RunInstall(); };
        uninstall.Click += delegate { RunUninstall(); };
        close.Click += delegate { Close(); };
        AcceptButton = primary.Visible ? primary : close;
        CancelButton = close;

        Controls.Add(heading);
        Controls.Add(version);
        Controls.Add(status);
        Controls.Add(detail);
        Controls.Add(primary);
        Controls.Add(uninstall);
        Controls.Add(close);
    }

    private void ConfigureButton(Button button, int x, int width)
    {
        button.Location = new Point(x, 200);
        button.Size = new Size(width, 30);
        button.FlatStyle = FlatStyle.System;
    }

    private void RunInstall()
    {
        Hide();
        try
        {
            string msi = Program.ExtractMsi();
            string args = Program.InstallerArguments(msi, installed != null, false);
            int code = Program.RunProcess("msiexec.exe", args);
            Program.ShowFailure(code);
        }
        catch (Exception error)
        {
            MessageBox.Show("The installer could not start: " + error.Message,
                AppName + " Setup", MessageBoxButtons.OK, MessageBoxIcon.Error);
        }
        Close();
    }

    private void RunUninstall()
    {
        Hide();
        int lastCode = 0;
        foreach (InstalledProduct product in products)
        {
            int code;
            if (product.ProductCode != null)
            {
                code = Program.RunProcess("msiexec.exe", "/x " + product.ProductCode);
            }
            else
            {
                code = Program.RunProcess(product.UninstallExe, "/uninstall /quiet");
            }
            if (code != 0 && code != 1605 && code != 1602) lastCode = code;
        }
        Program.ShowFailure(lastCode);
        Close();
    }
}
