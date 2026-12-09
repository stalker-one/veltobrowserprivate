using System;
using System.Threading;
using System.Windows.Forms;

namespace VeltoBrowser.Windows;

internal sealed class VeltoApplicationContext : ApplicationContext
{
    private static int _openWindowCount;
    private static VeltoApplicationContext? _instance;

    public VeltoApplicationContext(string? initialUrl, bool isIncognito = false)
    {
        _instance = this;
        LaunchWindow(initialUrl, isIncognito);
    }

    public static void LaunchWindow(string? initialUrl = null, bool isIncognito = false)
    {
        var form = new MainBrowserForm(initialUrl, isIncognito);
        Interlocked.Increment(ref _openWindowCount);
        form.FormClosed += (_, _) =>
        {
            if (Interlocked.Decrement(ref _openWindowCount) <= 0)
            {
                _instance?.ExitThread();
            }
        };
        form.Show();
        form.Activate();
    }
}

internal static class Program
{
    [STAThread]
    private static void Main(string[] args)
    {
        ApplicationConfiguration.Initialize();
        string? initialUrl = args.Length > 0 && !string.IsNullOrWhiteSpace(args[0]) ? args[0] : null;
        bool startIncognito = Array.Exists(args, a =>
            a.Equals("--incognito", StringComparison.OrdinalIgnoreCase) ||
            a.Equals("--inprivate", StringComparison.OrdinalIgnoreCase));
        Application.Run(new VeltoApplicationContext(initialUrl, startIncognito));
    }

    public static void LaunchWindow(string? initialUrl = null, bool isIncognito = false)
    {
        VeltoApplicationContext.LaunchWindow(initialUrl, isIncognito);
    }
}
