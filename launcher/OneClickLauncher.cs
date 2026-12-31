using System;
using System.Diagnostics;
using System.IO;
using System.Runtime.InteropServices;
using System.Text;

namespace ProductWarehouse.Launcher
{
    /// <summary>
    /// Tiny double-click entry point. All orchestration lives in scripts/one-click-start.ps1,
    /// so the launcher can be rebuilt and maintained without a Visual Studio installation.
    /// </summary>
    internal static class Program
    {
        [DllImport("user32.dll", CharSet = CharSet.Unicode)]
        private static extern int MessageBox(IntPtr owner, string text, string caption, uint type);

        private static void ShowStartupError(string root, int exitCode)
        {
            // A /target:winexe has no visible console. Without this dialog an error
            // in first-run preparation only looks like a brief flash and the user
            // cannot tell whether to retry, restart, or send a log.
            string logPath = Path.Combine(root, "logs", "launcher.log");
            string errorLine = "";
            try
            {
                if (File.Exists(logPath))
                {
                    foreach (string line in File.ReadAllLines(logPath, Encoding.UTF8))
                    {
                        if (line.IndexOf("[ERROR]", StringComparison.OrdinalIgnoreCase) >= 0)
                            errorLine = line.Trim();
                    }
                }
            }
            catch
            {
            }
            string message = "产品仓库未能启动。\r\n\r\n"
                + (string.IsNullOrEmpty(errorLine) ? "环境准备或服务启动未完成。" : errorLine)
                + "\r\n\r\n请查看日志：\r\n" + logPath
                + "\r\n\r\n环境尚未就绪时，再次双击桌面图标会继续自动准备；无需删除 .env、素材或数据库卷。";
            string caption = exitCode == 3010 ? "产品仓库 · 需要重启 Windows" : "产品仓库 · 启动未完成";
            try { MessageBox(IntPtr.Zero, message, caption, 0x00000010u | 0x00010000u); }
            catch { }
        }

        [STAThread]
        private static int Main(string[] args)
        {
            string root = AppDomain.CurrentDomain.BaseDirectory;
            string script = Path.Combine(root, "scripts", "one-click-start.ps1");

            bool noBrowser = false;
            bool stop = false;
            bool noPause = false;
            foreach (string arg in args)
            {
                if (string.Equals(arg, "-NoBrowser", StringComparison.OrdinalIgnoreCase)) noBrowser = true;
                else if (string.Equals(arg, "-Stop", StringComparison.OrdinalIgnoreCase)) stop = true;
                else if (string.Equals(arg, "-NoPause", StringComparison.OrdinalIgnoreCase)) noPause = true;
                else
                {
                    Console.WriteLine("未知参数：" + arg);
                    Console.WriteLine("用法：一键启动.exe [-NoBrowser] [-Stop]");
                    PauseUnlessRedirected();
                    return 2;
                }
            }

            // build-installer.ps1 compiles this executable with /target:winexe so a
            // desktop shortcut does not leave a console window open. A winexe has
            // no console handle by default, and Console.Title throws IOException
            // there (0xE0434352). The title is cosmetic; never let it abort startup.
            try
            {
                Console.Title = stop ? "产品仓库 · 停止服务" : "产品仓库 · 一键启动";
            }
            catch (IOException)
            {
            }
            catch (PlatformNotSupportedException)
            {
            }

            if (!File.Exists(script))
            {
                Console.WriteLine("未找到启动脚本：" + script);
                Console.WriteLine("请保持 scripts\\one-click-start.ps1 与 一键启动.exe 在同一个项目目录中。");
                PauseUnlessRedirected();
                return 1;
            }

            string windows = Environment.GetFolderPath(Environment.SpecialFolder.Windows);
            if (string.IsNullOrEmpty(windows)) windows = Environment.GetEnvironmentVariable("SystemRoot") ?? @"C:\Windows";
            string powershell = Path.Combine(windows, @"System32\WindowsPowerShell\v1.0\powershell.exe");
            if (!File.Exists(powershell))
            {
                Console.WriteLine("未找到 Windows PowerShell：" + powershell);
                PauseUnlessRedirected();
                return 1;
            }

            string arguments = "-NoLogo -NoProfile -ExecutionPolicy Bypass -File \"" + script + "\"";
            if (noBrowser) arguments += " -NoBrowser";
            if (stop) arguments += " -Stop";

            ProcessStartInfo start = new ProcessStartInfo();
            start.FileName = powershell;
            start.Arguments = arguments;
            start.WorkingDirectory = root;
            start.UseShellExecute = false;

            int exitCode = 1;
            try
            {
                using (Process child = Process.Start(start))
                {
                    if (child == null)
                    {
                        Console.WriteLine("无法启动 PowerShell 进程。");
                    }
                    else
                    {
                        child.WaitForExit();
                        exitCode = child.ExitCode;
                    }
                }
            }
            catch (Exception ex)
            {
                Console.WriteLine("启动器无法运行：" + ex.Message);
            }

            if (exitCode != 0 && !stop && !noBrowser)
            {
                ShowStartupError(root, exitCode);
            }

            if (!noPause && !Console.IsInputRedirected)
            {
                Console.WriteLine();
                if (exitCode == 0 && !stop)
                    Console.WriteLine("窗口可以关闭，服务会继续在后台运行。按任意键关闭此窗口……");
                else if (exitCode == 0)
                    Console.WriteLine("按任意键关闭此窗口……");
                else
                    Console.WriteLine("启动或停止未成功，请查看上方信息和 logs\\one-click\\launcher.log。按任意键关闭此窗口……");
                Console.ReadKey(true);
            }
            return exitCode;
        }

        private static void PauseUnlessRedirected()
        {
            if (!Console.IsInputRedirected)
            {
                Console.WriteLine("按任意键关闭此窗口……");
                Console.ReadKey(true);
            }
        }
    }
}
