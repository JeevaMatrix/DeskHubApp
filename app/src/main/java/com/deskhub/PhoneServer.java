package com.deskhub;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;

/** Tiny local web page so a phone on the same Wi-Fi can send notes/tasks to the tablet. Off by default. */
public class PhoneServer extends Thread {
    interface Sink { void add(String type, String encodedText); }
    private ServerSocket ss;
    private volatile boolean run = true;
    private final Sink sink;
    PhoneServer(Sink s) { sink = s; setDaemon(true); }

    private static final String PAGE = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>Desk Hub</title>"
        + "<style>body{background:#000;color:#eee;font-family:sans-serif;margin:0;padding:20px}h2{font-weight:300}select,textarea,button{width:100%;font-size:18px;padding:14px;margin:8px 0;background:#141416;color:#eee;border:1px solid #333;border-radius:10px}"
        + "button{background:#1f6f52;border:0}p{color:#3fbf8a}</style></head><body><h2>Send to Desk Hub</h2>%MSG%"
        + "<form method=\"post\" action=\"/\"><select name=\"type\"><option value=\"note\">Quick note</option><option value=\"task\">Top-3 task</option></select>"
        + "<textarea name=\"text\" rows=\"4\" maxlength=\"200\" placeholder=\"Type here\"></textarea><button type=\"submit\">Send</button></form></body></html>";

    @Override public void run() {
        try {
            ss = new ServerSocket();
            ss.setReuseAddress(true);
            ss.bind(new InetSocketAddress(8080));
            while (run) {
                Socket s = ss.accept();
                try { handle(s); } catch (Exception e) { /* ignore bad request */ } finally { try { s.close(); } catch (Exception e) { } }
            }
        } catch (Exception e) { /* port busy or closed */ }
    }
    void shutdown() { run = false; try { if (ss != null) ss.close(); } catch (Exception e) { } }

    private void handle(Socket s) throws Exception {
        s.setSoTimeout(4000);
        BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
        String line = r.readLine();
        int len = 0; String h;
        while ((h = r.readLine()) != null && h.length() > 0) {
            if (h.toLowerCase().startsWith("content-length:")) len = Integer.parseInt(h.substring(15).trim());
        }
        String msg = "";
        if (line != null && line.startsWith("POST") && len > 0 && len < 1500) {
            char[] c = new char[len]; int n = 0;
            while (n < len) { int k = r.read(c, n, len - n); if (k < 0) break; n += k; }
            String type = "", text = "";
            for (String p : new String(c, 0, n).split("&")) {
                int i = p.indexOf('=');
                if (i < 0) continue;
                if (p.substring(0, i).equals("type")) type = p.substring(i + 1);
                if (p.substring(0, i).equals("text")) text = p.substring(i + 1);
            }
            if ((type.equals("note") || type.equals("task")) && text.length() > 0 && text.matches("[A-Za-z0-9%+*._~-]*")) {
                sink.add(type, text);
                msg = "<p>Sent ✓</p>";
            }
        }
        byte[] b = PAGE.replace("%MSG%", msg).getBytes("UTF-8");
        OutputStream o = s.getOutputStream();
        o.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
        o.write(b); o.flush();
    }
}