using System;
using System.Windows.Forms;

namespace VeltoBrowser.Windows;

internal static class Program
{
    [STAThread]
    private static void Main(string[] args)
    {
        ApplicationConfiguration.Initialize();
        string? initialUrl = args.Length > 0 && !string.IsNullOrWhiteSpace(args[0]) ? args[0] : null;
        Application.Run(new MainBrowserForm(initialUrl));
    }
}
