using System;
using System.Runtime.InteropServices;
class BraveHost {
    [DllImport("msvcrt.dll")] static extern int _dup2(int source, int dest);
    [DllImport("msvcrt.dll")] static extern int _close(int fd);
    [DllImport("msvcrt.dll", CharSet=CharSet.Unicode, ExactSpelling=true)]
    static extern IntPtr _wspawnv(int mode, string path, string[] argv);
    [DllImport("kernel32.dll")] static extern uint WaitForSingleObject(IntPtr process, uint timeout);
    [DllImport("kernel32.dll")] static extern bool TerminateProcess(IntPtr process, uint code);
    static int Main(string[] args) {
        if (args.Length != 3 || _dup2(0,3)!=0 || _dup2(1,4)!=0) return 1;
        _close(0);
        _close(1);
        // The debugging pipe makes Chromium report navigator.webdriver=true unless the
        // AutomationControlled feature is turned off. Keep the pipe, disable the flag.
        string[] command = { "\""+args[0]+"\"", "--headless=new", "--remote-debugging-pipe",
            "--disable-blink-features=AutomationControlled",
            "--no-first-run", "--no-default-browser-check", "--disable-background-mode",
            "--autoplay-policy=no-user-gesture-required", "\"--user-data-dir="+args[1]+"\"", "about:blank", null };
        // Pass the JVM pipes directly as Chromium CRT descriptors 3 and 4.
        using (var parent = System.Diagnostics.Process.GetProcessById(int.Parse(args[2]))) {
            IntPtr child = _wspawnv(1,args[0],command);
            if (child == new IntPtr(-1)) return 2;
            _close(3);
            _close(4);
            while (WaitForSingleObject(child, 1000)==258) {
                if (parent.HasExited) {
                    if (WaitForSingleObject(child, 3000)==258) TerminateProcess(child, 1);
                    break;
                }
            }
        }
        return 0;
    }
}
