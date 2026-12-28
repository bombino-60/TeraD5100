// TeraD5100 — Ricevitore USB virtuale
// Emula il ricevitore del lettore Tera D5100: dialoga con l'app Android "TeraD5100" (TCP 51700, JSON per riga),
// risponde alla ricerca in rete (UDP 51701) e presenta al PC i codici letti come tastiera HID (SendInput),
// mostrando a video l'ultima lettura nella forma esatta (con escape) in cui viene inviata al PC.
//
// Compilazione (C# 5, .NET Framework 4.x, nessuna dipendenza):
//   csc.exe /nologo /target:winexe /optimize+ /out:..\dist\TeraD5100-Ricevitore.exe /win32icon:app.ico /win32manifest:app.manifest /r:System.Windows.Forms.dll /r:System.Drawing.dll TeraD5100Receiver.cs

using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.Globalization;
using System.IO;
using System.IO.Pipes;
using System.IO.Ports;
using System.Net;
using System.Net.Sockets;
using System.Runtime.InteropServices;
using System.Text;
using System.Threading;
using System.Windows.Forms;

namespace TeraD5100Receiver
{
    internal static class Program
    {
        [STAThread]
        private static int Main(string[] args)
        {
            int port = 51700;
            int udpPort = 51701;
            int comTcp = 51702;
            string pipeName = "TeraD5100-COM";
            string comPort = "";
            int baud = 9600;
            bool hid = true;
            bool portSet = false;
            for (int i = 0; i < args.Length; i++)
            {
                string a = args[i];
                if (a == "--port" && i + 1 < args.Length)
                {
                    int p;
                    if (int.TryParse(args[++i], out p) && p > 0 && p < 65536) { port = p; portSet = true; }
                }
                else if (a == "--udp-port" && i + 1 < args.Length)
                {
                    int up;
                    if (int.TryParse(args[++i], out up) && up > 0 && up < 65536) udpPort = up;
                }
                else if (a == "--com" && i + 1 < args.Length) comPort = args[++i];
                else if (a == "--baud" && i + 1 < args.Length)
                {
                    int b;
                    if (int.TryParse(args[++i], out b) && b > 0) baud = b;
                }
                else if (a == "--com-tcp" && i + 1 < args.Length)
                {
                    int ct;
                    if (int.TryParse(args[++i], out ct) && ct >= 0 && ct < 65536) comTcp = ct;
                }
                else if (a == "--no-com-tcp") comTcp = 0;
                else if (a == "--pipe" && i + 1 < args.Length) pipeName = args[++i];
                else if (a == "--no-pipe") pipeName = "";
                else if (a == "--no-hid") hid = false;
                else if (a == "--hid") hid = true;
                else if (a == "--help" || a == "-h" || a == "/?")
                {
                    MessageBox.Show(
                        "TeraD5100 - Ricevitore USB virtuale\n\nUso: TeraD5100-Ricevitore.exe [--port 51700] [--no-hid]\n\n" +
                        "--port N     porta TCP di ascolto (default 51700; ricerca UDP sulla porta N+1)\n" +
                        "--no-hid     avvia con emulazione tastiera HID disattivata (solo display)\n" +
                        "--hid        forza l'emulazione tastiera HID attiva\n\n" +
                        "L'app Android TeraD5100 si collega a questo programma e invia i codici letti;\n" +
                        "il ricevitore li digita nella finestra attiva del PC come una tastiera USB.",
                        "TeraD5100", MessageBoxButtons.OK, MessageBoxIcon.Information);
                    return 0;
                }
            }

            bool createdNew;
            using (Mutex mutex = new Mutex(true, "TeraD5100-Ricevitore-Port" + port, out createdNew))
            {
                if (!createdNew)
                {
                    MessageBox.Show("TeraD5100 - Ricevitore USB virtuale e' gia' in esecuzione.", "TeraD5100",
                        MessageBoxButtons.OK, MessageBoxIcon.Information);
                    return 0;
                }

                ReceiverConfig cfg = ReceiverConfig.Load();
                if (portSet) cfg.Port = port;
                cfg.UdpPort = udpPort;
                cfg.ComTcpPort = comTcp;
                cfg.PipeName = pipeName;
                cfg.ComPort = comPort;
                cfg.Baud = baud;
                if (!hid) cfg.HidEnabled = false;
                else if (Array.IndexOf(args, "--hid") >= 0) cfg.HidEnabled = true;

                Application.EnableVisualStyles();
                Application.SetCompatibleTextRenderingDefault(false);
                Application.Run(new ReceiverForm(cfg));
            }
            return 0;
        }
    }

    // ------------------------------------------------------------------ configurazione
    internal sealed class ReceiverConfig
    {
        public int Port = 51700;
        public int UdpPort = 51701;
        public int ComTcpPort = 51702;
        public string PipeName = "TeraD5100-COM";
        public string ComPort = "";
        public int Baud = 9600;
        public bool HidEnabled = true;

        public static string ConfigDir()
        {
            string dir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "TeraD5100");
            try { Directory.CreateDirectory(dir); } catch { }
            return dir;
        }

        public static ReceiverConfig Load()
        {
            ReceiverConfig cfg = new ReceiverConfig();
            try
            {
                string path = Path.Combine(ConfigDir(), "receiver.json");
                if (File.Exists(path))
                {
                    Dictionary<string, object> m = Json.ParseObject(File.ReadAllText(path, Encoding.UTF8));
                    cfg.Port = Json.Int(m, "port", cfg.Port);
                    cfg.HidEnabled = Json.Bool(m, "hid", cfg.HidEnabled);
                    if (cfg.Port <= 0 || cfg.Port >= 65535) cfg.Port = 51700;
                }
            }
            catch { }
            return cfg;
        }

        public void Save()
        {
            try
            {
                Dictionary<string, object> m = new Dictionary<string, object>();
                m["port"] = (double)Port;
                m["hid"] = HidEnabled;
                File.WriteAllText(Path.Combine(ConfigDir(), "receiver.json"), Json.Stringify(m), new UTF8Encoding(false));
            }
            catch { }
        }
    }

    // ------------------------------------------------------------------ JSON minimale
    internal static class Json
    {
        public static object Parse(string s)
        {
            int i = 0;
            object v = ParseValue(s, ref i);
            return v;
        }

        public static Dictionary<string, object> ParseObject(string s)
        {
            object o = Parse(s);
            Dictionary<string, object> d = o as Dictionary<string, object>;
            if (d == null) throw new FormatException("JSON: atteso un oggetto");
            return d;
        }

        private static void Ws(string s, ref int i)
        {
            while (i < s.Length && (s[i] == ' ' || s[i] == '\n' || s[i] == '\r' || s[i] == '\t' || s[i] == '\uFEFF')) i++;
        }

        private static object ParseValue(string s, ref int i)
        {
            Ws(s, ref i);
            if (i >= s.Length) throw new FormatException("JSON: fine inattesa");
            char c = s[i];
            if (c == '{')
            {
                Dictionary<string, object> d = new Dictionary<string, object>();
                i++;
                Ws(s, ref i);
                if (i < s.Length && s[i] == '}') { i++; return d; }
                while (true)
                {
                    Ws(s, ref i);
                    if (i >= s.Length || s[i] != '"') throw new FormatException("JSON: attesa chiave");
                    string k = ParseString(s, ref i);
                    Ws(s, ref i);
                    if (i >= s.Length || s[i] != ':') throw new FormatException("JSON: atteso ':'");
                    i++;
                    d[k] = ParseValue(s, ref i);
                    Ws(s, ref i);
                    if (i >= s.Length) throw new FormatException("JSON: oggetto non chiuso");
                    if (s[i] == ',') { i++; continue; }
                    if (s[i] == '}') { i++; return d; }
                    throw new FormatException("JSON: atteso ',' o '}'");
                }
            }
            if (c == '[')
            {
                List<object> l = new List<object>();
                i++;
                Ws(s, ref i);
                if (i < s.Length && s[i] == ']') { i++; return l; }
                while (true)
                {
                    l.Add(ParseValue(s, ref i));
                    Ws(s, ref i);
                    if (i >= s.Length) throw new FormatException("JSON: array non chiuso");
                    if (s[i] == ',') { i++; continue; }
                    if (s[i] == ']') { i++; return l; }
                    throw new FormatException("JSON: atteso ',' o ']'");
                }
            }
            if (c == '"') return ParseString(s, ref i);
            if (string.CompareOrdinal(s, i, "true", 0, 4) == 0) { i += 4; return true; }
            if (string.CompareOrdinal(s, i, "false", 0, 5) == 0) { i += 5; return false; }
            if (string.CompareOrdinal(s, i, "null", 0, 4) == 0) { i += 4; return null; }
            int start = i;
            while (i < s.Length && ("+-0123456789.eE".IndexOf(s[i]) >= 0)) i++;
            if (start == i) throw new FormatException("JSON: carattere inatteso");
            return double.Parse(s.Substring(start, i - start), CultureInfo.InvariantCulture);
        }

        private static string ParseString(string s, ref int i)
        {
            StringBuilder sb = new StringBuilder();
            i++; // "
            while (true)
            {
                if (i >= s.Length) throw new FormatException("JSON: stringa non chiusa");
                char c = s[i++];
                if (c == '"') return sb.ToString();
                if (c == '\\')
                {
                    if (i >= s.Length) throw new FormatException("JSON: escape incompleto");
                    char e = s[i++];
                    switch (e)
                    {
                        case '"': sb.Append('"'); break;
                        case '\\': sb.Append('\\'); break;
                        case '/': sb.Append('/'); break;
                        case 'n': sb.Append('\n'); break;
                        case 'r': sb.Append('\r'); break;
                        case 't': sb.Append('\t'); break;
                        case 'b': sb.Append('\b'); break;
                        case 'f': sb.Append('\f'); break;
                        case 'u':
                            if (i + 4 > s.Length) throw new FormatException("JSON: unicode incompleto");
                            sb.Append((char)int.Parse(s.Substring(i, 4), NumberStyles.HexNumber, CultureInfo.InvariantCulture));
                            i += 4;
                            break;
                        default: throw new FormatException("JSON: escape sconosciuto");
                    }
                }
                else sb.Append(c);
            }
        }

        public static string Stringify(object v)
        {
            StringBuilder sb = new StringBuilder();
            Write(sb, v);
            return sb.ToString();
        }

        private static void Write(StringBuilder sb, object v)
        {
            if (v == null) { sb.Append("null"); return; }
            string s = v as string;
            if (s != null)
            {
                sb.Append('"');
                foreach (char c in s)
                {
                    switch (c)
                    {
                        case '"': sb.Append("\\\""); break;
                        case '\\': sb.Append("\\\\"); break;
                        case '\n': sb.Append("\\n"); break;
                        case '\r': sb.Append("\\r"); break;
                        case '\t': sb.Append("\\t"); break;
                        case '\b': sb.Append("\\b"); break;
                        case '\f': sb.Append("\\f"); break;
                        default:
                            if (c < 0x20 || c == 0x7F) sb.Append("\\u").Append(((int)c).ToString("x4"));
                            else sb.Append(c);
                            break;
                    }
                }
                sb.Append('"');
                return;
            }
            if (v is bool) { sb.Append(((bool)v) ? "true" : "false"); return; }
            if (v is double) { sb.Append(((double)v).ToString("R", CultureInfo.InvariantCulture)); return; }
            if (v is int) { sb.Append(((int)v).ToString(CultureInfo.InvariantCulture)); return; }
            if (v is long) { sb.Append(((long)v).ToString(CultureInfo.InvariantCulture)); return; }
            Dictionary<string, object> d = v as Dictionary<string, object>;
            if (d != null)
            {
                sb.Append('{');
                bool first = true;
                foreach (KeyValuePair<string, object> kv in d)
                {
                    if (!first) sb.Append(',');
                    first = false;
                    Write(sb, kv.Key);
                    sb.Append(':');
                    Write(sb, kv.Value);
                }
                sb.Append('}');
                return;
            }
            List<object> l = v as List<object>;
            if (l != null)
            {
                sb.Append('[');
                for (int i = 0; i < l.Count; i++)
                {
                    if (i > 0) sb.Append(',');
                    Write(sb, l[i]);
                }
                sb.Append(']');
                return;
            }
            Write(sb, v.ToString());
        }

        public static string Str(Dictionary<string, object> d, string key, string def)
        {
            object v;
            if (d != null && d.TryGetValue(key, out v) && v != null) return v.ToString();
            return def;
        }

        public static bool Bool(Dictionary<string, object> d, string key, bool def)
        {
            object v;
            if (d == null || !d.TryGetValue(key, out v) || v == null) return def;
            if (v is bool) return (bool)v;
            string s = v as string;
            if (s != null) return string.Equals(s, "true", StringComparison.OrdinalIgnoreCase);
            if (v is double) return (double)v != 0;
            return def;
        }

        public static int Int(Dictionary<string, object> d, string key, int def)
        {
            object v;
            if (d == null || !d.TryGetValue(key, out v) || v == null) return def;
            if (v is double) return (int)Math.Round((double)v);
            if (v is int) return (int)v;
            int r;
            if (int.TryParse(v.ToString(), out r)) return r;
            return def;
        }

        public static Dictionary<string, object> Obj(Dictionary<string, object> d, string key)
        {
            object v;
            if (d != null && d.TryGetValue(key, out v)) return v as Dictionary<string, object>;
            return null;
        }

        public static List<object> Arr(Dictionary<string, object> d, string key)
        {
            object v;
            if (d != null && d.TryGetValue(key, out v)) return v as List<object>;
            return null;
        }
    }

    // ------------------------------------------------------------------ tastiera HID (SendInput)
    internal static class Native
    {
        [StructLayout(LayoutKind.Sequential)]
        public struct KEYBDINPUT
        {
            public ushort wVk;
            public ushort wScan;
            public uint dwFlags;
            public uint time;
            public IntPtr dwExtraInfo;
        }

        [StructLayout(LayoutKind.Sequential)]
        public struct MOUSEINPUT
        {
            public int dx;
            public int dy;
            public uint mouseData;
            public uint dwFlags;
            public uint time;
            public IntPtr dwExtraInfo;
        }

        [StructLayout(LayoutKind.Explicit)]
        public struct INPUTUNION
        {
            [FieldOffset(0)] public MOUSEINPUT mi;
            [FieldOffset(0)] public KEYBDINPUT ki;
        }

        [StructLayout(LayoutKind.Sequential)]
        public struct INPUT
        {
            public uint type;
            public INPUTUNION u;
        }

        [DllImport("user32.dll", SetLastError = true)]
        public static extern uint SendInput(uint nInputs, INPUT[] pInputs, int cbSize);

        [DllImport("user32.dll")]
        public static extern uint MapVirtualKey(uint uCode, uint uMapType);

        [DllImport("user32.dll")]
        public static extern IntPtr GetForegroundWindow();

        [DllImport("user32.dll", CharSet = CharSet.Unicode)]
        public static extern int GetWindowText(IntPtr hWnd, StringBuilder text, int count);

        [DllImport("user32.dll")]
        public static extern uint GetWindowThreadProcessId(IntPtr hWnd, out uint lpdwProcessId);

        [DllImport("user32.dll")]
        public static extern bool AttachThreadInput(uint idAttach, uint idAttachTo, bool fAttach);

        [DllImport("user32.dll")]
        public static extern bool BringWindowToTop(IntPtr hWnd);

        [DllImport("user32.dll")]
        public static extern bool SetForegroundWindow(IntPtr hWnd);

        [DllImport("user32.dll")]
        public static extern bool ShowWindow(IntPtr hWnd, int nCmdShow);

        [DllImport("user32.dll")]
        public static extern bool IsWindow(IntPtr hWnd);

        [DllImport("user32.dll")]
        public static extern bool IsWindowVisible(IntPtr hWnd);

        [DllImport("user32.dll")]
        public static extern bool IsIconic(IntPtr hWnd);

        [DllImport("kernel32.dll")]
        public static extern uint GetCurrentThreadId();
    }

    /// <summary>Digita il testo nella finestra attiva come farebbe una tastiera USB HID.</summary>
    internal static class HidTyper
    {
        private const uint INPUT_KEYBOARD = 1;
        private const uint KEYEVENTF_KEYUP = 0x0002;
        private const uint KEYEVENTF_UNICODE = 0x0004;
        private const uint KEYEVENTF_EXTENDEDKEY = 0x0001;
        private const ushort VK_CONTROL = 0x11;
        private const ushort VK_RETURN = 0x0D;
        private const ushort VK_TAB = 0x09;
        private const ushort VK_ESCAPE = 0x1B;
        private const ushort VK_BACK = 0x08;
        private const ushort VK_DELETE = 0x2E;

        private static Native.INPUT Key(ushort vk, ushort scan, uint flags)
        {
            Native.INPUT inp = new Native.INPUT();
            inp.type = INPUT_KEYBOARD;
            inp.u.ki.wVk = vk;
            inp.u.ki.wScan = scan;
            inp.u.ki.dwFlags = flags;
            inp.u.ki.time = 0;
            inp.u.ki.dwExtraInfo = IntPtr.Zero;
            return inp;
        }

        private static bool Send(params Native.INPUT[] inputs)
        {
            if (inputs.Length == 0) return true;
            uint sent = Native.SendInput((uint)inputs.Length, inputs, Marshal.SizeOf(typeof(Native.INPUT)));
            return sent == (uint)inputs.Length;
        }

        private static bool TapVk(ushort vk, bool extended)
        {
            ushort scan = (ushort)Native.MapVirtualKey(vk, 0);
            uint ext = extended ? KEYEVENTF_EXTENDEDKEY : 0;
            return Send(Key(vk, scan, ext), Key(vk, scan, ext | KEYEVENTF_KEYUP));
        }

        private static bool CtrlKey(ushort vk)
        {
            ushort scan = (ushort)Native.MapVirtualKey(vk, 0);
            ushort cscan = (ushort)Native.MapVirtualKey(VK_CONTROL, 0);
            return Send(
                Key(VK_CONTROL, cscan, 0),
                Key(vk, scan, 0),
                Key(vk, scan, KEYEVENTF_KEYUP),
                Key(VK_CONTROL, cscan, KEYEVENTF_KEYUP));
        }

        private static bool TapUnicode(char c)
        {
            return Send(Key(0, (ushort)c, KEYEVENTF_UNICODE), Key(0, (ushort)c, KEYEVENTF_UNICODE | KEYEVENTF_KEYUP));
        }

        /// <summary>
        /// Digita il testo. Restituisce il numero di tasti inviati; in skipped l'elenco dei byte di controllo non digitabili.
        /// CR LF viene inviato come un solo Invio; \t = Tab; \x1B = Esc; \b = Backspace; \x7F = Canc; \x01..\x1A = Ctrl+A..Z.
        /// </summary>
        public static int TypeText(string text, out string skipped, out int failed)
        {
            int typed = 0;
            int blocked = 0;
            StringBuilder sk = new StringBuilder();
            if (text == null) { skipped = ""; failed = 0; return 0; }
            for (int i = 0; i < text.Length; i++)
            {
                char c = text[i];
                if (c == '\r')
                {
                    if (i + 1 < text.Length && text[i + 1] == '\n') i++;
                    if (TapVk(VK_RETURN, false)) typed++; else blocked++;
                    Thread.Sleep(25);
                }
                else if (c == '\n') { if (TapVk(VK_RETURN, false)) typed++; else blocked++; Thread.Sleep(25); }
                else if (c == '\t') { if (TapVk(VK_TAB, false)) typed++; else blocked++; Thread.Sleep(12); }
                else if (c == '\b') { if (TapVk(VK_BACK, false)) typed++; else blocked++; Thread.Sleep(8); }
                else if (c == '\u001B') { if (TapVk(VK_ESCAPE, false)) typed++; else blocked++; Thread.Sleep(8); }
                else if (c == '\u007F') { if (TapVk(VK_DELETE, true)) typed++; else blocked++; Thread.Sleep(8); }
                // GS (0x1D) dei codici GS1: come i lettori barcode in HID si invia Ctrl+] (VK_OEM_6)
                else if (c == '\u001D') { if (CtrlKey(0xDD)) typed++; else blocked++; Thread.Sleep(8); }
                else if (c >= 1 && c <= 26) { if (CtrlKey((ushort)('A' + c - 1))) typed++; else blocked++; Thread.Sleep(8); }
                else if (c >= 32)
                {
                    if (TapUnicode(c)) typed++; else blocked++;
                    // Piccola pausa tra i caratteri: le finestre moderne (es. Blocco note) leggono
                    // l'input Unicode in modo asincrono e a piena velocita' perdono/ripetono caratteri.
                    Thread.Sleep(4);
                }
                else
                {
                    if (sk.Length > 0) sk.Append(' ');
                    sk.Append("\\x").Append(((int)c).ToString("X2"));
                }
            }
            skipped = sk.ToString();
            failed = blocked;
            return typed;
        }
    }


    // ------------------------------------------------------------------ COM virtuale (modalita' USB-COM)
    /// <summary>
    /// Canale seriale del ricevitore per la modalita' USB-COM (%%SpecCodeAE) del Tera D5100:
    /// i byte del codice vengono scritti, come li invierebbe la porta COM del lettore, su:
    ///  - una porta COM reale (es. un capo di una coppia virtuale com0com, --com COM20);
    ///  - un endpoint seriale TCP su 127.0.0.1 (default 51702), per terminali "serial over TCP";
    ///  - un named pipe Windows (\\.\pipe\TeraD5100-COM).
    /// </summary>
    internal sealed class ComSink : IDisposable
    {
        private readonly int tcpPort;
        private readonly string pipeName;
        private readonly string comPort;
        private readonly int baud;
        private volatile bool running = true;
        private TcpListener tcpListener;
        private Thread tcpAcceptThread;
        private Thread pipeThread;
        private readonly object sync = new object();
        private readonly List<TcpClient> tcpClients = new List<TcpClient>();
        private readonly List<Stream> pipeClients = new List<Stream>();
        private SerialPort serial;
        private Action<string> log;
        private volatile int tcpActivePort;
        private volatile bool pipeActive;
        private volatile bool serialActive;

        public ComSink(int tcpPort, string pipeName, string comPort, int baud)
        {
            this.tcpPort = tcpPort;
            this.pipeName = pipeName;
            this.comPort = comPort;
            this.baud = baud;
        }

        public void Start(Action<string> logger)
        {
            this.log = logger;
            if (tcpPort > 0)
            {
                try
                {
                    tcpListener = new TcpListener(IPAddress.Loopback, tcpPort);
                    tcpListener.Start();
                    tcpActivePort = tcpPort;
                    tcpAcceptThread = new Thread(TcpAcceptLoop);
                    tcpAcceptThread.IsBackground = true;
                    tcpAcceptThread.Name = "TeraD5100-ComTcp";
                    tcpAcceptThread.Start();
                    logger("COM virtuale: endpoint seriale TCP su 127.0.0.1:" + tcpPort + " attivo");
                }
                catch (Exception ex)
                {
                    logger("COM virtuale: TCP 127.0.0.1:" + tcpPort + " non disponibile (" + ex.Message + ")");
                    tcpListener = null;
                }
            }
            if (!string.IsNullOrEmpty(pipeName))
            {
                pipeActive = true;
                pipeThread = new Thread(PipeLoop);
                pipeThread.IsBackground = true;
                pipeThread.Name = "TeraD5100-ComPipe";
                pipeThread.Start();
                logger("COM virtuale: named pipe \\\\.\\pipe\\" + pipeName + " attivo");
            }
            if (!string.IsNullOrEmpty(comPort))
            {
                try
                {
                    serial = new SerialPort(comPort, baud, Parity.None, 8, StopBits.One);
                    serial.Handshake = Handshake.None;
                    serial.WriteTimeout = 500;
                    serial.Open();
                    serialActive = true;
                    logger("COM virtuale: porta seriale " + comPort + " aperta (" + baud + " 8N1)");
                }
                catch (Exception ex)
                {
                    serial = null;
                    serialActive = false;
                    logger("COM virtuale: porta seriale " + comPort + " non disponibile (" + ex.Message + ")");
                }
            }
        }

        public string Describe()
        {
            List<string> parts = new List<string>();
            if (tcpActivePort > 0) parts.Add("TCP 127.0.0.1:" + tcpActivePort);
            if (pipeActive) parts.Add("pipe \\\\.\\pipe\\" + pipeName);
            if (serialActive) parts.Add("seriale " + comPort + " " + baud + " 8N1");
            if (parts.Count == 0) return "nessun canale COM attivo";
            return string.Join(" · ", parts.ToArray());
        }

        public string DescribeShort()
        {
            List<string> parts = new List<string>();
            if (tcpActivePort > 0) parts.Add("TCP 127.0.0.1:" + tcpActivePort);
            if (pipeActive) parts.Add("pipe \\\\.\\pipe\\" + pipeName);
            parts.Add(serialActive ? "seriale " + comPort + " " + baud : "seriale: " + (string.IsNullOrEmpty(comPort) ? "nessuna" : comPort + " non disp."));
            return "COM virtuale: " + string.Join(" · ", parts.ToArray());
        }

        private void TcpAcceptLoop()
        {
            while (running)
            {
                try
                {
                    TcpClient c = tcpListener.AcceptTcpClient();
                    c.NoDelay = true;
                    lock (sync) { tcpClients.Add(c); }
                    Action<string> lg = log;
                    if (lg != null) lg("COM virtuale: client seriale TCP collegato (" + c.Client.RemoteEndPoint + ")");
                }
                catch
                {
                    if (!running) break;
                    Thread.Sleep(80);
                }
            }
        }

        private void PipeLoop()
        {
            while (running)
            {
                NamedPipeServerStream ps = null;
                try
                {
                    ps = new NamedPipeServerStream(pipeName, PipeDirection.Out, 8, PipeTransmissionMode.Byte, PipeOptions.None);
                    ps.WaitForConnection();
                    lock (sync) { pipeClients.Add(ps); }
                    ps = null;
                    Action<string> lg = log;
                    if (lg != null) lg("COM virtuale: client collegato al named pipe \\\\.\\pipe\\" + pipeName);
                }
                catch
                {
                    if (ps != null) { try { ps.Dispose(); } catch { } }
                    if (!running) break;
                    Thread.Sleep(80);
                }
            }
        }

        /// <summary>Scrive i byte su tutti i canali COM attivi. Restituisce il numero di destinazioni raggiunte.</summary>
        public int Broadcast(byte[] data, out string info)
        {
            List<string> parts = new List<string>();
            int targets = 0;
            SerialPort sp = serial;
            if (sp != null && sp.IsOpen)
            {
                try
                {
                    sp.Write(data, 0, data.Length);
                    targets++;
                    parts.Add(comPort + " (" + data.Length + " byte)");
                }
                catch (Exception ex)
                {
                    Action<string> lg = log;
                    if (lg != null) lg("COM virtuale: scrittura su " + comPort + " non riuscita (" + ex.Message + ")");
                }
            }
            lock (sync)
            {
                for (int i = tcpClients.Count - 1; i >= 0; i--)
                {
                    TcpClient c = tcpClients[i];
                    bool ok = false;
                    try
                    {
                        NetworkStream ns = c.GetStream();
                        ns.Write(data, 0, data.Length);
                        ns.Flush();
                        ok = true;
                    }
                    catch { }
                    if (!ok)
                    {
                        try { c.Close(); } catch { }
                        tcpClients.RemoveAt(i);
                    }
                }
                if (tcpClients.Count > 0) { targets += tcpClients.Count; parts.Add("TCP 127.0.0.1:" + tcpActivePort + " x" + tcpClients.Count); }
                for (int i = pipeClients.Count - 1; i >= 0; i--)
                {
                    Stream st = pipeClients[i];
                    bool ok = false;
                    try
                    {
                        st.Write(data, 0, data.Length);
                        st.Flush();
                        ok = true;
                    }
                    catch { }
                    if (!ok)
                    {
                        try { st.Dispose(); } catch { }
                        pipeClients.RemoveAt(i);
                    }
                }
                if (pipeClients.Count > 0) { targets += pipeClients.Count; parts.Add("pipe x" + pipeClients.Count); }
            }
            info = parts.Count > 0 ? string.Join(", ", parts.ToArray()) : "nessun client collegato";
            return targets;
        }

        public void Dispose()
        {
            running = false;
            try { if (tcpListener != null) tcpListener.Stop(); } catch { }
            try { if (serial != null) { if (serial.IsOpen) serial.Close(); serial.Dispose(); } } catch { }
            lock (sync)
            {
                foreach (TcpClient c in tcpClients) { try { c.Close(); } catch { } }
                tcpClients.Clear();
                foreach (Stream st in pipeClients) { try { st.Dispose(); } catch { } }
                pipeClients.Clear();
            }
        }
    }

    // ------------------------------------------------------------------ finestra principale
    internal sealed class ReceiverForm : Form
    {
        private static readonly Color CBg = Color.FromArgb(10, 16, 32);
        private static readonly Color CPanel = Color.FromArgb(18, 27, 48);
        private static readonly Color CPanel2 = Color.FromArgb(26, 37, 64);
        private static readonly Color CDeep = Color.FromArgb(6, 13, 26);
        private static readonly Color CText = Color.FromArgb(232, 238, 249);
        private static readonly Color CMuted = Color.FromArgb(147, 160, 184);
        private static readonly Color CDim = Color.FromArgb(110, 124, 150);
        private static readonly Color COrange = Color.FromArgb(242, 106, 46);
        private static readonly Color CAmber = Color.FromArgb(245, 184, 65);
        private static readonly Color CGreen = Color.FromArgb(52, 211, 153);
        private static readonly Color CRed = Color.FromArgb(248, 113, 113);
        private static readonly Color CBlue = Color.FromArgb(96, 165, 250);

        private readonly ReceiverConfig cfg;
        private readonly int port;
        private readonly int udpPort;
        private volatile bool running = true;

        private TcpListener tcp;
        private UdpClient udp;
        private Thread acceptThread;
        private Thread udpThread;
        private readonly object sendLock = new object();
        private IntPtr myHandle = IntPtr.Zero;

        /// <summary>Dispositivo collegato: piu' telefoni/tablet possono restare collegati insieme.</summary>
        private sealed class ClientConn
        {
            public TcpClient Tcp;
            public volatile string Device = "";
            public string Model = "";
            public string Fw = "";
            public DateTime Since;
        }
        private readonly object clientsLock = new object();
        private readonly List<ClientConn> clients = new List<ClientConn>();

        // controlli
        private Label lblServer;
        private Label lblDevice;
        private CheckBox chkHid;
        private readonly object hidLock = new object();
        private Label lblDispInfo;
        private TextBox txtWire;
        private TextBox txtHex;
        private TextBox txtMeta;
        private ListView lvHistory;
        private Label lblHistCaption;
        private TextBox txtLog;
        private Label lblHint;
        private Button btnClear;
        private Button btnCopy;
        private Button btnSaveLog;
        private Label lblCounter;

        private ComSink comSink;
        private Label lblComInfo;
        private volatile string lastIface = "2.4g";

        // Monitoraggio della finestra esterna attiva: il ricevitore non digita mai dentro la propria
        // finestra (programma che emula la chiavetta USB); se e' in primo piano, reindirizza la
        // digitazione HID all'ultima finestra attiva esterna (qualsiasi programma dove la tastiera scrive).
        private readonly object fgSync = new object();
        private IntPtr lastExternalFg = IntPtr.Zero;
        private uint ownPid;
        private Thread fgWatchThread;

        private string lastWire = "";
        private string lastRaw = "";
        private string lastStatusLog = "";
        private int historyCount = 0;
        private readonly List<string> logLines = new List<string>();

        public ReceiverForm(ReceiverConfig cfg)
        {
            this.cfg = cfg;
            this.port = cfg.Port;
            this.udpPort = cfg.UdpPort;
            BuildUi();
            Text = "TeraD5100 — Ricevitore USB virtuale (porta " + port + ")";
            Icon ico = null;
            try { ico = Icon.ExtractAssociatedIcon(Application.ExecutablePath); } catch { }
            if (ico != null) Icon = ico;
            BackColor = CBg;
            ForeColor = CText;
            Font = new Font("Segoe UI", 9.5f, FontStyle.Regular);
            ClientSize = new Size(1100, 760);
            MinimumSize = new Size(980, 680);
            StartPosition = FormStartPosition.CenterScreen;
            KeyPreview = true;
        }

        // ---------------------------------------------------------- costruzione UI
        private static Color WithAlpha(Color c, int a) { return Color.FromArgb(a, c.R, c.G, c.B); }

        private Label MkLabel(string text, float size, Color color, bool bold, int x, int y, int w, int h)
        {
            Label l = new Label();
            l.Text = text;
            l.Font = new Font("Segoe UI", size, bold ? FontStyle.Bold : FontStyle.Regular);
            l.ForeColor = color;
            l.BackColor = Color.Transparent;
            l.AutoSize = false;
            l.Location = new Point(x, y);
            l.Size = new Size(w, h);
            l.TextAlign = ContentAlignment.MiddleLeft;
            return l;
        }

        private Button MkButton(string text, int w)
        {
            Button b = new Button();
            b.Text = text;
            b.Font = new Font("Segoe UI", 9f, FontStyle.Bold);
            b.FlatStyle = FlatStyle.Flat;
            b.FlatAppearance.BorderColor = Color.FromArgb(50, 66, 102);
            b.FlatAppearance.MouseOverBackColor = CPanel2;
            b.BackColor = CPanel2;
            b.ForeColor = CText;
            b.Size = new Size(w, 34);
            b.Cursor = Cursors.Hand;
            b.TabStop = false;
            return b;
        }

        private void BuildUi()
        {
            // ============ pannello centrale (storico + registro) ============
            Panel middle = new Panel();
            middle.Dock = DockStyle.Fill;
            middle.BackColor = CBg;
            middle.Padding = new Padding(12, 6, 12, 6);

            Panel histPanel = new Panel();
            histPanel.Dock = DockStyle.Left;
            histPanel.Width = 690;
            histPanel.BackColor = CPanel;
            histPanel.Padding = new Padding(10, 8, 10, 8);

            lblHistCaption = new Label();
            lblHistCaption.Text = "STORICO LETTURE (0)";
            lblHistCaption.Font = new Font("Segoe UI", 8.5f, FontStyle.Bold);
            lblHistCaption.ForeColor = CMuted;
            lblHistCaption.Dock = DockStyle.Top;
            lblHistCaption.Height = 22;
            lblHistCaption.TextAlign = ContentAlignment.MiddleLeft;

            lvHistory = new ListView();
            lvHistory.Dock = DockStyle.Fill;
            lvHistory.View = View.Details;
            lvHistory.FullRowSelect = true;
            lvHistory.HideSelection = false;
            lvHistory.MultiSelect = false;
            lvHistory.HeaderStyle = ColumnHeaderStyle.Nonclickable;
            lvHistory.BackColor = Color.FromArgb(11, 19, 34);
            lvHistory.ForeColor = CText;
            lvHistory.BorderStyle = BorderStyle.FixedSingle;
            lvHistory.Font = new Font("Consolas", 9.5f, FontStyle.Regular);
            lvHistory.Columns.Add("Ora", 64);
            lvHistory.Columns.Add("Origine", 128);
            lvHistory.Columns.Add("Formato", 80);
            lvHistory.Columns.Add("Contenuto (escape)", 268);
            lvHistory.Columns.Add("Esito", 150);

            histPanel.Controls.Add(lvHistory);
            histPanel.Controls.Add(lblHistCaption);

            Panel gap = new Panel();
            gap.Dock = DockStyle.Left;
            gap.Width = 12;
            gap.BackColor = CBg;

            Panel logPanel = new Panel();
            logPanel.Dock = DockStyle.Fill;
            logPanel.BackColor = CPanel;
            logPanel.Padding = new Padding(10, 8, 10, 8);

            Label lblLogCaption = new Label();
            lblLogCaption.Text = "REGISTRO EVENTI";
            lblLogCaption.Font = new Font("Segoe UI", 8.5f, FontStyle.Bold);
            lblLogCaption.ForeColor = CMuted;
            lblLogCaption.Dock = DockStyle.Top;
            lblLogCaption.Height = 22;

            txtLog = new TextBox();
            txtLog.Dock = DockStyle.Fill;
            txtLog.Multiline = true;
            txtLog.ReadOnly = true;
            txtLog.ScrollBars = ScrollBars.Vertical;
            txtLog.BackColor = Color.FromArgb(11, 19, 34);
            txtLog.ForeColor = Color.FromArgb(170, 184, 208);
            txtLog.BorderStyle = BorderStyle.FixedSingle;
            txtLog.Font = new Font("Consolas", 8.75f, FontStyle.Regular);
            txtLog.TabStop = false;

            lblComInfo = new Label();
            lblComInfo.Text = "COM virtuale: TCP 127.0.0.1:" + cfg.ComTcpPort + " · pipe \\\\.\\pipe\\" + cfg.PipeName;
            lblComInfo.Font = new Font("Segoe UI", 7.75f, FontStyle.Regular);
            lblComInfo.ForeColor = CDim;
            lblComInfo.Dock = DockStyle.Top;
            lblComInfo.Height = 26;

            logPanel.Controls.Add(txtLog);
            logPanel.Controls.Add(lblComInfo);
            logPanel.Controls.Add(lblLogCaption);

            middle.Controls.Add(logPanel);
            middle.Controls.Add(gap);
            middle.Controls.Add(histPanel);

            // ============ pannello display ============
            Panel display = new Panel();
            display.Dock = DockStyle.Top;
            display.Height = 214;
            display.BackColor = CPanel;

            Panel accent = new Panel();
            accent.Dock = DockStyle.Left;
            accent.Width = 5;
            accent.BackColor = COrange;

            Panel dispBody = new Panel();
            dispBody.Dock = DockStyle.Fill;
            dispBody.BackColor = CPanel;

            Label lblDispCaption = new Label();
            lblDispCaption.Text = "ULTIMA LETTURA — FORMA INVIATA AL PC (byte esatti; caratteri di controllo con escape \\r \\n \\t \\xNN)";
            lblDispCaption.Font = new Font("Segoe UI", 8.5f, FontStyle.Bold);
            lblDispCaption.ForeColor = CAmber;
            lblDispCaption.Location = new Point(14, 8);
            lblDispCaption.Size = new Size(620, 20);
            lblDispCaption.BackColor = Color.Transparent;

            lblDispInfo = new Label();
            lblDispInfo.Text = "in attesa di letture…";
            lblDispInfo.Font = new Font("Segoe UI", 8.5f, FontStyle.Regular);
            lblDispInfo.ForeColor = CMuted;
            lblDispInfo.Location = new Point(640, 8);
            lblDispInfo.Size = new Size(420, 20);
            lblDispInfo.TextAlign = ContentAlignment.MiddleRight;
            lblDispInfo.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            lblDispInfo.BackColor = Color.Transparent;

            txtWire = new TextBox();
            txtWire.Location = new Point(14, 32);
            txtWire.Size = new Size(1046, 82);
            txtWire.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;
            txtWire.Multiline = true;
            txtWire.ReadOnly = true;
            txtWire.WordWrap = true;
            txtWire.ScrollBars = ScrollBars.None;
            txtWire.BackColor = CDeep;
            txtWire.ForeColor = CAmber;
            txtWire.BorderStyle = BorderStyle.FixedSingle;
            txtWire.Font = new Font("Consolas", 21f, FontStyle.Bold);
            txtWire.Text = "—";
            txtWire.TabStop = false;

            txtHex = new TextBox();
            txtHex.Location = new Point(16, 122);
            txtHex.Size = new Size(1042, 22);
            txtHex.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;
            txtHex.ReadOnly = true;
            txtHex.BackColor = CPanel;
            txtHex.ForeColor = Color.FromArgb(130, 146, 174);
            txtHex.BorderStyle = BorderStyle.None;
            txtHex.Font = new Font("Consolas", 9.5f, FontStyle.Regular);
            txtHex.Text = "HEX  —";
            txtHex.TabStop = false;

            txtMeta = new TextBox();
            txtMeta.Location = new Point(14, 148);
            txtMeta.Size = new Size(1044, 54);
            txtMeta.Anchor = AnchorStyles.Top | AnchorStyles.Left | AnchorStyles.Right;
            txtMeta.Multiline = true;
            txtMeta.ReadOnly = true;
            txtMeta.BackColor = CPanel;
            txtMeta.ForeColor = CText;
            txtMeta.BorderStyle = BorderStyle.None;
            txtMeta.Font = new Font("Segoe UI", 9.5f, FontStyle.Regular);
            txtMeta.Text = "Codice: —   ·   Formato: —   ·   Esito: —";
            txtMeta.TabStop = false;

            dispBody.Controls.Add(lblDispCaption);
            dispBody.Controls.Add(lblDispInfo);
            dispBody.Controls.Add(txtWire);
            dispBody.Controls.Add(txtHex);
            dispBody.Controls.Add(txtMeta);
            display.Controls.Add(dispBody);
            display.Controls.Add(accent);

            // ============ header ============
            Panel header = new Panel();
            header.Dock = DockStyle.Top;
            header.Height = 62;
            header.BackColor = Color.FromArgb(15, 23, 42);

            Panel hAccent = new Panel();
            hAccent.Dock = DockStyle.Left;
            hAccent.Width = 5;
            hAccent.BackColor = COrange;

            Label lblBrand1 = MkLabel("Tera", 15.5f, COrange, true, 16, 14, 46, 32);
            Label lblBrand2 = MkLabel("D5100", 15.5f, CText, true, 58, 14, 66, 32);
            Label lblBrandSub = MkLabel("Ricevitore USB virtuale", 9f, CMuted, false, 126, 18, 190, 24);

            lblServer = MkLabel("● IN ASCOLTO  0.0.0.0:" + port + " (TCP) · UDP " + udpPort, 9f, CGreen, true, 330, 19, 360, 24);
            lblDevice = MkLabel("○ Nessun dispositivo collegato", 9f, CAmber, true, 690, 19, 220, 24);
            lblDevice.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            lblDevice.Size = new Size(394, 24);
            lblDevice.TextAlign = ContentAlignment.MiddleRight;
            lblDevice.Location = new Point(690, 19);

            chkHid = new CheckBox();
            chkHid.Text = "Emulazione tastiera USB (HID)";
            chkHid.Font = new Font("Segoe UI", 9f, FontStyle.Bold);
            chkHid.ForeColor = CText;
            chkHid.BackColor = Color.Transparent;
            chkHid.AutoSize = true;
            chkHid.Checked = cfg.HidEnabled;
            chkHid.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            chkHid.Location = new Point(900, 20);
            chkHid.CheckedChanged += delegate
            {
                cfg.HidEnabled = chkHid.Checked;
                cfg.Save();
                AddLog("Emulazione tastiera HID " + (cfg.HidEnabled ? "ATTIVATA" : "disattivata (solo display)"));
            };

            header.Controls.Add(chkHid);
            header.Controls.Add(lblDevice);
            header.Controls.Add(lblServer);
            header.Controls.Add(lblBrandSub);
            header.Controls.Add(lblBrand2);
            header.Controls.Add(lblBrand1);
            header.Controls.Add(hAccent);
            chkHid.Location = new Point(header.Width - 190, 20);
            chkHid.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            // posizione calcolata al resize per restare a destra
            header.Resize += delegate
            {
                chkHid.Location = new Point(header.ClientSize.Width - chkHid.Width - 12, 21);
                lblDevice.Location = new Point(header.ClientSize.Width - chkHid.Width - 12 - 400, 19);
            };

            // ============ footer ============
            Panel footer = new Panel();
            footer.Dock = DockStyle.Bottom;
            footer.Height = 58;
            footer.BackColor = Color.FromArgb(15, 23, 42);

            btnClear = MkButton("Pulisci storico", 132);
            btnClear.Location = new Point(14, 12);
            btnClear.Click += delegate { ClearHistory(); };

            btnCopy = MkButton("Copia ultima lettura", 164);
            btnCopy.Location = new Point(154, 12);
            btnCopy.Click += delegate
            {
                try
                {
                    if (!string.IsNullOrEmpty(lastWire)) Clipboard.SetText(EscapeVisible(lastWire));
                }
                catch { }
            };

            btnSaveLog = MkButton("Salva registro…", 132);
            btnSaveLog.Location = new Point(326, 12);
            btnSaveLog.Click += delegate { SaveLog(); };

            lblCounter = MkLabel("", 8.5f, CDim, false, 470, 18, 120, 20);

            lblHint = MkLabel("Apri il programma di destinazione (es. Blocco note o CRI Magazzino), clicca nel campo e invia la lettura dall'app.", 8.5f, CMuted, false, 590, 14, 500, 30);
            lblHint.Anchor = AnchorStyles.Top | AnchorStyles.Right;
            lblHint.TextAlign = ContentAlignment.MiddleRight;
            footer.Resize += delegate
            {
                lblHint.Location = new Point(footer.ClientSize.Width - lblHint.Width - 12, 14);
            };
            lblHint.Location = new Point(footer.ClientSize.Width - 512, 14);

            footer.Controls.Add(lblHint);
            footer.Controls.Add(lblCounter);
            footer.Controls.Add(btnSaveLog);
            footer.Controls.Add(btnCopy);
            footer.Controls.Add(btnClear);

            // ordine di docking: aggiungere prima il Fill, poi footer, display, header
            Controls.Add(middle);
            Controls.Add(footer);
            Controls.Add(display);
            Controls.Add(header);
        }

        // ---------------------------------------------------------- avvio / arresto
        protected override void OnShown(EventArgs e)
        {
            base.OnShown(e);
            myHandle = Handle;
            ownPid = (uint)Process.GetCurrentProcess().Id;
            fgWatchThread = new Thread(ForegroundWatchLoop);
            fgWatchThread.IsBackground = true;
            fgWatchThread.Name = "TeraD5100-FgWatch";
            fgWatchThread.Start();
            StartServers();
        }

        protected override void OnFormClosing(FormClosingEventArgs e)
        {
            running = false;
            try { if (tcp != null) tcp.Stop(); } catch { }
            try { if (udp != null) udp.Close(); } catch { }
            lock (clientsLock)
            {
                foreach (ClientConn k in clients) { try { k.Tcp.Close(); } catch { } }
                clients.Clear();
            }
            try { if (comSink != null) comSink.Dispose(); } catch { }
            cfg.Save();
            base.OnFormClosing(e);
        }

        private void StartServers()
        {
            try
            {
                tcp = new TcpListener(IPAddress.Any, port);
                tcp.Start();
            }
            catch (Exception ex)
            {
                lblServer.Text = "● ERRORE: porta " + port + " non disponibile";
                lblServer.ForeColor = CRed;
                AddLog("Impossibile aprire la porta TCP " + port + ": " + ex.Message);
                MessageBox.Show(this, "Impossibile aprire la porta TCP " + port + ".\n" + ex.Message +
                    "\n\nChiudi l'altra istanza o avvia con --port N.", "TeraD5100", MessageBoxButtons.OK, MessageBoxIcon.Error);
                return;
            }
            acceptThread = new Thread(AcceptLoop);
            acceptThread.IsBackground = true;
            acceptThread.Name = "TeraD5100-Accept";
            acceptThread.Start();

            try
            {
                Socket u = new Socket(AddressFamily.InterNetwork, SocketType.Dgram, ProtocolType.Udp);
                u.SetSocketOption(SocketOptionLevel.Socket, SocketOptionName.ReuseAddress, true);
                u.Bind(new IPEndPoint(IPAddress.Any, udpPort));
                udp = new UdpClient();
                udp.Client = u;
                udp.EnableBroadcast = true;
                udpThread = new Thread(UdpLoop);
                udpThread.IsBackground = true;
                udpThread.Name = "TeraD5100-Udp";
                udpThread.Start();
            }
            catch (Exception ex)
            {
                AddLog("Ricerca UDP non attiva (porta " + udpPort + "): " + ex.Message);
            }

            comSink = new ComSink(cfg.ComTcpPort, cfg.PipeName, cfg.ComPort, cfg.Baud);
            comSink.Start(AddLog);
            RunOnUi(delegate
            {
                if (lblComInfo != null) lblComInfo.Text = comSink.DescribeShort();
            });

            AddLog("TeraD5100 - Ricevitore USB virtuale avviato. TCP 0.0.0.0:" + port + " · UDP discovery " + udpPort + " · HID " + (cfg.HidEnabled ? "ON" : "OFF"));
            AddLog("COM virtuale (modalita' USB-COM, %%SpecCodeAE): " + comSink.Describe());
            AddLog("Indirizzi di questo PC: " + string.Join(", ", LocalAddresses()));
            if (!cfg.HidEnabled) AddLog("Emulazione tastiera HID disattivata: i codici vengono solo mostrati a video.");
        }

        private static string[] LocalAddresses()
        {
            List<string> list = new List<string>();
            try
            {
                foreach (IPAddress ip in Dns.GetHostAddresses(Dns.GetHostName()))
                {
                    if (ip.AddressFamily == AddressFamily.InterNetwork && !IPAddress.IsLoopback(ip)) list.Add(ip.ToString());
                }
            }
            catch { }
            if (list.Count == 0) list.Add("127.0.0.1");
            return list.ToArray();
        }

        // ---------------------------------------------------------- server TCP
        private void AcceptLoop()
        {
            while (running)
            {
                TcpClient c = null;
                try
                {
                    c = tcp.AcceptTcpClient();
                }
                catch
                {
                    if (!running) break;
                    Thread.Sleep(100);
                    continue;
                }
                try
                {
                    // Nessun client viene piu' chiuso: piu' dispositivi (telefono, tablet, ...) restano
                    // collegati insieme al ricevitore e ognuno riceve le proprie conferme.
                    c.NoDelay = true;
                    c.Client.SetSocketOption(SocketOptionLevel.Socket, SocketOptionName.KeepAlive, true);
                    ClientConn conn = new ClientConn();
                    conn.Tcp = c;
                    conn.Since = DateTime.Now;
                    lock (clientsLock) { clients.Add(conn); }
                    Thread t = new Thread(delegate () { ClientLoop(conn); });
                    t.IsBackground = true;
                    t.Name = "TeraD5100-Client";
                    t.Start();
                }
                catch (Exception ex)
                {
                    AddLog("Errore accettazione client: " + ex.Message);
                }
            }
        }

        private void ClientLoop(ClientConn conn)
        {
            TcpClient c = conn.Tcp;
            string reason = "connessione chiusa";
            try
            {
                using (StreamReader reader = new StreamReader(c.GetStream(), new UTF8Encoding(false)))
                {
                    string line;
                    while (running && (line = reader.ReadLine()) != null)
                    {
                        if (line.Trim().Length == 0) continue;
                        Dictionary<string, object> msg;
                        try { msg = Json.ParseObject(line); }
                        catch (Exception ex) { AddLog("Messaggio non valido: " + ex.Message); continue; }
                        if (!HandleMessage(msg, c, conn)) { reason = "disconnesso dal dispositivo"; break; }
                    }
                }
            }
            catch (Exception ex)
            {
                reason = ex.Message;
            }
            finally
            {
                string dev = conn.Device;
                lock (clientsLock) { clients.Remove(conn); }
                RunOnUi(delegate { UpdateDeviceLabel(); });
                if (dev.Length > 0) AddLog("Dispositivo disconnesso: " + dev + " (" + reason + ")");
                try { c.Close(); } catch { }
            }
        }

        /// <summary>Etichetta in alto: ultimo dispositivo collegato e numero di dispositivi attivi.</summary>
        private void UpdateDeviceLabel()
        {
            ClientConn last = null;
            int count = 0;
            lock (clientsLock)
            {
                foreach (ClientConn k in clients)
                {
                    if (k.Device.Length == 0) continue;
                    count++;
                    last = k;
                }
            }
            if (count == 0)
            {
                lblDevice.Text = "○ Nessun dispositivo collegato";
                lblDevice.ForeColor = CAmber;
                return;
            }
            string txt = "● " + last.Device;
            if (count > 1) txt += " +" + (count - 1) + " dispositivi";
            lblDevice.Text = txt;
            lblDevice.ForeColor = CGreen;
        }

        private bool HandleMessage(Dictionary<string, object> msg, TcpClient c, ClientConn conn)
        {
            string type = Json.Str(msg, "type", "");
            if (type == "hello")
            {
                conn.Device = Json.Str(msg, "device", "TeraD5100");
                conn.Model = Json.Str(msg, "model", "Tera D5100");
                conn.Fw = Json.Str(msg, "fw", "");
                conn.Since = DateTime.Now;
                RunOnUi(delegate { UpdateDeviceLabel(); });
                AddLog("Dispositivo collegato: " + conn.Device + " (" + conn.Model + ", fw " + conn.Fw + ")");
                Dictionary<string, object> welcome = new Dictionary<string, object>();
                welcome["v"] = (double)1;
                welcome["type"] = "welcome";
                welcome["receiver"] = "TeraD5100-Ricevitore";
                welcome["host"] = Environment.MachineName;
                welcome["hid"] = cfg.HidEnabled;
                welcome["version"] = "1.0.0";
                welcome["port"] = (double)port;
                SendJson(welcome, c);
                return true;
            }
            if (type == "scan")
            {
                string sIface = Json.Str(msg, "iface", "");
                if (sIface.Length > 0) lastIface = sIface;
                string outcome = "";
                bool typed = false;
                // Un solo invio HID alla volta (anche con piu' dispositivi collegati): due digitazioni
                // contemporanee intreccerebbero i caratteri nella finestra attiva.
                lock (hidLock) { typed = Deliver(msg, "scan", 1, 1, out outcome); }
                Dictionary<string, object> ack = new Dictionary<string, object>();
                ack["v"] = (double)1;
                ack["type"] = "ack";
                ack["id"] = Json.Str(msg, "id", "");
                ack["ok"] = true;
                ack["count"] = (double)1;
                ack["typed"] = typed;
                ack["outcome"] = outcome;
                SendJson(ack, c);
                return true;
            }
            if (type == "batch")
            {
                List<object> items = Json.Arr(msg, "items");
                if (items == null) items = new List<object>();
                bool anyTyped = false;
                int count = 0;
                string lastOutcome = "";
                string bIface = Json.Str(msg, "iface", "");
                if (bIface.Length > 0) lastIface = bIface;
                if (items.Count > 0) AddLog("Carica tutti i codici: ricevuti " + items.Count + " record dalla memoria flash");
                lock (hidLock)
                {
                    for (int i = 0; i < items.Count; i++)
                    {
                        Dictionary<string, object> it = items[i] as Dictionary<string, object>;
                        if (it == null) continue;
                        if (bIface.Length > 0 && !it.ContainsKey("iface")) it["iface"] = bIface;
                        string outcome;
                        bool typed = Deliver(it, "memory", i + 1, items.Count, out outcome);
                        anyTyped = anyTyped || typed;
                        lastOutcome = outcome;
                        count++;
                        if (i + 1 < items.Count) Thread.Sleep(70);
                    }
                }
                Dictionary<string, object> ack = new Dictionary<string, object>();
                ack["v"] = (double)1;
                ack["type"] = "ack";
                ack["id"] = Json.Str(msg, "id", "");
                ack["ok"] = true;
                ack["count"] = (double)count;
                ack["typed"] = anyTyped;
                ack["outcome"] = lastOutcome;
                SendJson(ack, c);
                return true;
            }
            if (type == "ping")
            {
                Dictionary<string, object> pong = new Dictionary<string, object>();
                pong["v"] = (double)1;
                pong["type"] = "pong";
                SendJson(pong, c);
                return true;
            }
            if (type == "status")
            {
                string stIface = Json.Str(msg, "iface", "");
                if (stIface.Length > 0) lastIface = stIface;
                string statusLine = "Stato dispositivo: modalita' " + Json.Str(msg, "mode", "?") + " · " + Json.Int(msg, "records", 0) + " record in memoria · batteria " + Json.Int(msg, "battery", 0) + "%"
                    + (stIface.Length > 0 ? " · interfaccia " + ("usb-com".Equals(stIface) ? "USB-COM (COM virtuale)" : stIface) : "");
                if (statusLine != lastStatusLog)
                {
                    lastStatusLog = statusLine;
                    AddLog(statusLine);
                }
                return true;
            }
            AddLog("Messaggio ignorato: tipo '" + type + "'");
            return true;
        }

        private void SendJson(Dictionary<string, object> msg, TcpClient c)
        {
            try
            {
                byte[] data = Encoding.UTF8.GetBytes(Json.Stringify(msg) + "\n");
                lock (sendLock)
                {
                    NetworkStream ns = c.GetStream();
                    ns.Write(data, 0, data.Length);
                    ns.Flush();
                }
            }
            catch (Exception ex)
            {
                AddLog("Invio risposta non riuscito: " + ex.Message);
            }
        }

        // ---------------------------------------------------------- server UDP discovery
        private void UdpLoop()
        {
            IPEndPoint remote = new IPEndPoint(IPAddress.Any, 0);
            while (running)
            {
                try
                {
                    byte[] data = udp.Receive(ref remote);
                    string s = Encoding.UTF8.GetString(data).Trim();
                    if (s != "TERAD5100_DISCOVER") continue;
                    Dictionary<string, object> reply = new Dictionary<string, object>();
                    reply["app"] = "TeraD5100-Ricevitore";
                    reply["port"] = (double)port;
                    reply["host"] = Environment.MachineName;
                    reply["version"] = "1.0.0";
                    byte[] outBytes = Encoding.UTF8.GetBytes(Json.Stringify(reply));
                    udp.Send(outBytes, outBytes.Length, remote);
                    AddLog("Ricerca ricevitore da " + remote.Address + ": risposta inviata (" + Environment.MachineName + ", porta " + port + ")");
                }
                catch (SocketException)
                {
                    if (!running) break;
                    Thread.Sleep(50);
                }
                catch (ObjectDisposedException)
                {
                    break;
                }
                catch (Exception ex)
                {
                    if (running) Thread.Sleep(50);
                }
            }
        }

        // ---------------------------------------------------------- finestra attiva / reindirizzamento HID
        private bool IsOwnWindow(IntPtr h)
        {
            if (h == IntPtr.Zero) return false;
            uint pid;
            Native.GetWindowThreadProcessId(h, out pid);
            return pid == ownPid;
        }

        private void ForegroundWatchLoop()
        {
            while (running)
            {
                try
                {
                    IntPtr fg = Native.GetForegroundWindow();
                    if (fg != IntPtr.Zero && !IsOwnWindow(fg))
                    {
                        lock (fgSync) { lastExternalFg = fg; }
                    }
                }
                catch { }
                Thread.Sleep(100);
            }
        }

        private IntPtr GetLastExternalForeground()
        {
            lock (fgSync)
            {
                IntPtr h = lastExternalFg;
                if (h != IntPtr.Zero && Native.IsWindow(h) && Native.IsWindowVisible(h) && !IsOwnWindow(h)) return h;
            }
            return IntPtr.Zero;
        }

        /// <summary>Porta in primo piano una finestra esterna (AttachThreadInput + SetForegroundWindow).</summary>
        private static bool ForceForeground(IntPtr hwnd)
        {
            if (hwnd == IntPtr.Zero) return false;
            if (Native.GetForegroundWindow() == hwnd) return true;
            IntPtr fg = Native.GetForegroundWindow();
            uint fgPid;
            uint targetPid;
            uint fgThread = fg == IntPtr.Zero ? 0 : Native.GetWindowThreadProcessId(fg, out fgPid);
            uint targetThread = Native.GetWindowThreadProcessId(hwnd, out targetPid);
            uint me = Native.GetCurrentThreadId();
            bool a1 = fgThread != 0 && Native.AttachThreadInput(me, fgThread, true);
            bool a2 = targetThread != 0 && Native.AttachThreadInput(me, targetThread, true);
            try
            {
                if (Native.IsIconic(hwnd)) Native.ShowWindow(hwnd, 9); // SW_RESTORE
                Native.BringWindowToTop(hwnd);
                Native.SetForegroundWindow(hwnd);
            }
            finally
            {
                if (a2) Native.AttachThreadInput(me, targetThread, false);
                if (a1) Native.AttachThreadInput(me, fgThread, false);
            }
            for (int i = 0; i < 8 && Native.GetForegroundWindow() != hwnd; i++) Thread.Sleep(20);
            return Native.GetForegroundWindow() == hwnd;
        }

        // ---------------------------------------------------------- consegna al PC
        /// <summary>Mostra e digita una lettura. Restituisce true se e' stata digitata nella finestra attiva.</summary>
        private bool Deliver(Dictionary<string, object> item, string transport, int index, int total, out string outcome)
        {
            string wire = Json.Str(item, "wire", "");
            string raw = Json.Str(item, "raw", "");
            string format = Json.Str(item, "format", "MANUAL");
            string source = transport == "memory" ? "memory" : Json.Str(item, "source", transport);
            string command = Json.Str(item, "command", "");
            string escaped = EscapeVisible(wire);
            string hex = HexBytes(wire);
            string origin = OriginLabel(source, index, total);

            bool typed = false;
            string target = "";
            string iface = Json.Str(item, "iface", lastIface);
            bool comMode = "usb-com".Equals(iface, StringComparison.OrdinalIgnoreCase);
            if (comMode)
            {
                // Modalita' USB-COM (%%SpecCodeAE): il lettore si comporta come porta seriale.
                // I byte del codice vengono scritti sul COM virtuale, NON digitati come tastiera HID.
                byte[] comBytes = Encoding.UTF8.GetBytes(wire);
                string comInfo = "";
                int comTargets = (comSink != null) ? comSink.Broadcast(comBytes, out comInfo) : 0;
                typed = false;
                outcome = "USB-COM -> COM virtuale: " + comBytes.Length + " byte inviati (" + comInfo + ")";
            }
            else if (!cfg.HidEnabled)
            {
                outcome = "solo display (HID disattivato)";
            }
            else
            {
                IntPtr fg = Native.GetForegroundWindow();
                bool redirected = false;
                if (IsOwnWindow(fg))
                {
                    // La finestra del ricevitore (programma che emula la chiavetta) e' in primo piano:
                    // il codice non va mai scritto li' dentro, ma nell'ultimo ambiente attivo esterno.
                    IntPtr ext = GetLastExternalForeground();
                    if (ext != IntPtr.Zero && ForceForeground(ext))
                    {
                        redirected = true;
                        fg = Native.GetForegroundWindow();
                    }
                }
                if (IsOwnWindow(fg) || fg == IntPtr.Zero)
                {
                    outcome = "nessuna finestra esterna attiva dove digitare: non digitato (il ricevitore non scrive mai nella propria finestra)";
                }
                else
                {
                    StringBuilder title = new StringBuilder(256);
                    Native.GetWindowText(fg, title, title.Capacity);
                    target = title.ToString();
                    string skipped;
                    int failed;
                    int n = HidTyper.TypeText(wire, out skipped, out failed);
                    typed = (n > 0 || wire.Length == 0) && failed == 0;
                    outcome = "digitato nella finestra attiva" + (target.Length > 0 ? " [" + target + "]" : "") + " · " + n + " tasti";
                    if (redirected) outcome += " · reindirizzato dall'ultima finestra attiva (la finestra del ricevitore non viene mai scritta)";
                    if (skipped.Length > 0) outcome += " · controlli non digitabili: " + skipped;
                    if (failed > 0) outcome += " · HID bloccato su " + failed + " tasti (finestra con privilegi superiori?)";
                }
            }

            string now = DateTime.Now.ToString("HH:mm:ss");
            string info = "origine: " + origin + " · " + FormatLabel(format) + " · " + now;
            string meta = "Codice: " + EscapeVisible(raw) + "   ·   Formato: " + FormatLabel(format)
                + (command.Length > 0 ? "   ·   Comando: " + command : "")
                + "\r\nEsito: " + outcome;
            string wireDisplay = escaped.Length == 0 ? "(nessun byte)" : escaped;
            string hexDisplay = "HEX  " + (hex.Length == 0 ? "—" : hex) + "   (" + Encoding.UTF8.GetByteCount(wire) + " byte)";
            string outcomeText = outcome;
            bool typedFlag = typed;

            lastWire = wire;
            lastRaw = raw;
            RunOnUi(delegate
            {
                txtWire.Text = wireDisplay;
                txtWire.ForeColor = typedFlag ? CGreen : CAmber;
                txtHex.Text = hexDisplay;
                txtMeta.Text = meta;
                lblDispInfo.Text = info;
                AddHistoryRow(now, origin, FormatLabel(format), wireDisplay, typedFlag ? "digitato" : outcomeText, typedFlag);
            });
            AddLog("[" + origin + "] " + wireDisplay + "  ->  " + outcomeText);
            return typed;
        }

        private static string OriginLabel(string source, int index, int total)
        {
            string baseName;
            if (source == "memory") baseName = "Memoria flash";
            else if (source == "command") baseName = "Comando";
            else if (source == "realtime") baseName = "Tempo reale";
            else baseName = source;
            if (total > 1) return baseName + " " + index + "/" + total;
            return baseName;
        }

        private static string FormatLabel(string fmt)
        {
            switch ((fmt ?? "").ToUpperInvariant())
            {
                case "CODE_128": return "Code 128";
                case "CODE_39": return "Code 39";
                case "CODE_93": return "Code 93";
                case "CODABAR": return "Codabar";
                case "EAN_13": return "EAN-13";
                case "EAN_8": return "EAN-8";
                case "UPC_A": return "UPC-A";
                case "UPC_E": return "UPC-E";
                case "ITF": return "ITF";
                case "QR_CODE": return "QR Code";
                case "DATA_MATRIX": return "Data Matrix";
                case "AZTEC": return "Aztec";
                case "PDF_417": return "PDF417";
                case "MAXICODE": return "MaxiCode";
                case "RSS_14": return "GS1 DataBar";
                case "RSS_EXPANDED": return "GS1 DataBar Exp";
                case "MANUAL": return "Manuale";
                default: return fmt ?? "";
            }
        }

        public static string EscapeVisible(string s)
        {
            if (s == null) return "";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < s.Length; i++)
            {
                char c = s[i];
                switch (c)
                {
                    case '\r': sb.Append("\\r"); break;
                    case '\n': sb.Append("\\n"); break;
                    case '\t': sb.Append("\\t"); break;
                    case '\b': sb.Append("\\b"); break;
                    case '\f': sb.Append("\\f"); break;
                    case '\\': sb.Append("\\\\"); break;
                    default:
                        if (c < 0x20 || c == 0x7F) sb.Append("\\x").Append(((int)c).ToString("X2"));
                        else sb.Append(c);
                        break;
                }
            }
            return sb.ToString();
        }

        public static string HexBytes(string s)
        {
            if (s == null) return "";
            byte[] b = Encoding.UTF8.GetBytes(s);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < b.Length; i++)
            {
                if (i > 0) sb.Append(' ');
                sb.Append(b[i].ToString("X2"));
            }
            return sb.ToString();
        }

        // ---------------------------------------------------------- aggiornamenti UI
        private void RunOnUi(MethodInvoker action)
        {
            try
            {
                if (IsDisposed) return;
                if (InvokeRequired) BeginInvoke(action);
                else action();
            }
            catch { }
        }

        private void AddHistoryRow(string time, string origin, string format, string content, string outcome, bool ok)
        {
            ListViewItem it = new ListViewItem(time);
            it.SubItems.Add(origin);
            it.SubItems.Add(format);
            it.SubItems.Add(content);
            it.SubItems.Add(outcome);
            it.ForeColor = ok ? CText : CAmber;
            it.ToolTipText = content;
            lvHistory.Items.Insert(0, it);
            historyCount++;
            while (lvHistory.Items.Count > 300) lvHistory.Items.RemoveAt(lvHistory.Items.Count - 1);
            lblHistCaption.Text = "STORICO LETTURE (" + historyCount + ")";
            lblCounter.Text = "letture: " + historyCount;
        }

        private void ClearHistory()
        {
            lvHistory.Items.Clear();
            AddLog("Storico letture pulito");
        }

        private void AddLog(string line)
        {
            string entry = DateTime.Now.ToString("HH:mm:ss") + "  " + line;
            logLines.Add(entry);
            if (logLines.Count > 2000) logLines.RemoveRange(0, 500);
            RunOnUi(delegate
            {
                txtLog.AppendText(entry + Environment.NewLine);
            });
        }

        private void SaveLog()
        {
            using (SaveFileDialog dlg = new SaveFileDialog())
            {
                dlg.Filter = "File di testo (*.txt)|*.txt|Tutti i file (*.*)|*.*";
                dlg.FileName = "TeraD5100-registro-" + DateTime.Now.ToString("yyyyMMdd-HHmmss") + ".txt";
                if (dlg.ShowDialog(this) == DialogResult.OK)
                {
                    try
                    {
                        File.WriteAllLines(dlg.FileName, logLines.ToArray(), Encoding.UTF8);
                        AddLog("Registro salvato: " + dlg.FileName);
                    }
                    catch (Exception ex)
                    {
                        MessageBox.Show(this, "Salvataggio non riuscito: " + ex.Message, "TeraD5100", MessageBoxButtons.OK, MessageBoxIcon.Warning);
                    }
                }
            }
        }
    }
}
