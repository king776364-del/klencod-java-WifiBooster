package com.klencod.wifibooster;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.util.List;

public class MainActivity extends Activity {

    static final String[][] DNS = {
            {"Cloudflare", "1.1.1.1", "one.one.one.one"},
            {"Google", "8.8.8.8", "dns.google"},
            {"Quad9", "9.9.9.9", "dns.quad9.net"},
            {"AdGuard", "94.140.14.14", "dns.adguard-dns.com"},
            {"OpenDNS", "208.67.222.222", "dns.opendns.com"}
    };

    TextView out;
    WifiManager wm;
    WifiManager.WifiLock lock;
    Button lockBtn;
    String bestIp = null, bestHost = null;
    boolean busy = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        if (Build.VERSION.SDK_INT >= 23)
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 1);

        ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(32, 48, 32, 32);
        root.setBackgroundColor(Color.parseColor("#F4F6FB"));
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        sv.addView(root);

        TextView title = new TextView(this);
        title.setText("مسرّع الواي فاي");
        title.setTextSize(26);
        title.setTextColor(Color.parseColor("#1A237E"));
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("يزيل أسباب البطء داخل شبكتك. لا يرفع سرعة باقة المودم نفسها.");
        sub.setGravity(Gravity.CENTER);
        sub.setPadding(0, 8, 0, 24);
        root.addView(sub);

        addBtn(root, "⚡ تحسين شامل (بخطوة واحدة)", "#1A237E", this::fullBoost);
        addBtn(root, "📶 اختبار السرعة والـ Ping", "#00796B", () -> run(this::speedTest));
        addBtn(root, "🌐 اختبار أسرع DNS", "#00796B", () -> run(this::dnsBench));
        addBtn(root, "📡 تحليل الواي فاي والقنوات", "#00796B", () -> run(this::analyze));
        lockBtn = addBtn(root, "🔒 تشغيل وضع الأداء العالي", "#00796B", this::toggleLock);
        addBtn(root, "🛠 تحسينات الروت (DNS + TCP)", "#B71C1C", () -> run(this::rootBoost));
        addBtn(root, "↩ إلغاء تحسينات الروت", "#6D4C41", () -> run(this::rootReset));
        addBtn(root, "🏠 فتح صفحة المودم", "#455A64", this::openModem);
        addBtn(root, "⚙ تغيير DNS الخاص (بدون روت)", "#455A64", () ->
                startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS)));

        out = new TextView(this);
        out.setTextIsSelectable(true);
        out.setPadding(16, 24, 16, 16);
        out.setTextColor(Color.parseColor("#222222"));
        root.addView(out);

        setContentView(sv);
        log("جاهز. اضغط «تحسين شامل» للبدء.");
    }

    Button addBtn(LinearLayout p, String t, String color, Runnable r) {
        Button bt = new Button(this);
        bt.setText(t);
        bt.setTextColor(Color.WHITE);
        bt.setBackgroundColor(Color.parseColor(color));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 8, 0, 8);
        bt.setLayoutParams(lp);
        bt.setOnClickListener(v -> r.run());
        p.addView(bt);
        return bt;
    }

    void log(String s) {
        runOnUiThread(() -> out.append(s + "\n"));
    }

    void run(Runnable r) {
        if (busy) { log("⏳ انتظر انتهاء العملية الحالية..."); return; }
        busy = true;
        new Thread(() -> {
            try { r.run(); } catch (Exception e) { log("خطأ: " + e.getMessage()); }
            busy = false;
        }).start();
    }

    // ---------- التحسين الشامل ----------
    void fullBoost() {
        run(() -> {
            runOnUiThread(() -> out.setText(""));
            log("== 1) تفعيل وضع الأداء العالي ==");
            enableLock();
            log("== 2) السرعة قبل التحسين ==");
            speedTest();
            log("== 3) أسرع DNS ==");
            dnsBench();
            log("== 4) تحليل الشبكة ==");
            analyze();
            if (isRoot()) {
                log("== 5) تحسينات الروت ==");
                rootBoost();
                log("== 6) السرعة بعد التحسين ==");
                speedTest();
            } else {
                log("ℹ لا يوجد روت. لتطبيق أفضل DNS: إعدادات ← DNS الخاص ← اكتب: "
                        + (bestHost == null ? "one.one.one.one" : bestHost));
            }
            log("✅ انتهى.");
        });
    }

    // ---------- وضع الأداء العالي ----------
    void enableLock() {
        if (lock == null) {
            int mode = Build.VERSION.SDK_INT >= 29 ? 4 /*LOW_LATENCY*/ : WifiManager.WIFI_MODE_FULL_HIGH_PERF;
            lock = wm.createWifiLock(mode, "WifiBooster");
            lock.setReferenceCounted(false);
        }
        if (!lock.isHeld()) lock.acquire();
        runOnUiThread(() -> lockBtn.setText("🔓 إيقاف وضع الأداء العالي"));
        log("✔ وضع الأداء العالي يعمل (يعمل ما دام التطبيق مفتوحاً).");
    }

    void toggleLock() {
        if (lock != null && lock.isHeld()) {
            lock.release();
            lockBtn.setText("🔒 تشغيل وضع الأداء العالي");
            log("تم إيقاف وضع الأداء العالي.");
        } else {
            enableLock();
        }
    }

    // ---------- اختبار السرعة ----------
    void speedTest() {
        log("جاري قياس Ping...");
        long sum = 0; int ok = 0;
        for (int i = 0; i < 5; i++) {
            try (Socket s = new Socket()) {
                long t = System.nanoTime();
                s.connect(new InetSocketAddress("1.1.1.1", 443), 2000);
                sum += (System.nanoTime() - t) / 1000000; ok++;
            } catch (Exception ignored) { }
        }
        log(ok > 0 ? "Ping: " + (sum / ok) + " ms" : "Ping: فشل (لا يوجد إنترنت؟)");

        log("جاري قياس سرعة التنزيل (حتى 8 ثوانٍ)...");
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(
                    "https://speed.cloudflare.com/__down?bytes=50000000").openConnection();
            c.setConnectTimeout(5000);
            c.setReadTimeout(5000);
            InputStream in = c.getInputStream();
            byte[] buf = new byte[65536];
            long total = 0, t = System.nanoTime();
            int n;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (System.nanoTime() - t > 8_000_000_000L) break;
            }
            double sec = (System.nanoTime() - t) / 1e9;
            in.close();
            c.disconnect();
            log(String.format("التنزيل: %.1f Mbps", total * 8 / sec / 1e6));
        } catch (Exception e) {
            log("فشل اختبار التنزيل: " + e.getMessage());
        }
    }

    // ---------- اختبار DNS ----------
    byte[] buildQuery(String host) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(new byte[]{0x12, 0x34, 0x01, 0x00, 0, 1, 0, 0, 0, 0, 0, 0});
        for (String p : host.split("\\.")) {
            o.write(p.length());
            o.write(p.getBytes());
        }
        o.write(0);
        o.write(new byte[]{0, 1, 0, 1});
        return o.toByteArray();
    }

    long dnsTime(String ip, String host) {
        try (DatagramSocket s = new DatagramSocket()) {
            s.setSoTimeout(1500);
            byte[] q = buildQuery(host);
            long t = System.nanoTime();
            s.send(new DatagramPacket(q, q.length, InetAddress.getByName(ip), 53));
            s.receive(new DatagramPacket(new byte[512], 512));
            return (System.nanoTime() - t) / 1000000;
        } catch (Exception e) {
            return -1;
        }
    }

    void dnsBench() {
        String[] hosts = {"google.com", "wikipedia.org", "youtube.com", "facebook.com"};
        long best = Long.MAX_VALUE;
        for (String[] d : DNS) {
            long sum = 0; int ok = 0;
            for (String h : hosts) {
                long r = dnsTime(d[1], h);
                if (r >= 0) { sum += r; ok++; }
            }
            if (ok == 0) { log(d[0] + " (" + d[1] + "): لا يستجيب"); continue; }
            long avg = sum / ok;
            log(d[0] + " (" + d[1] + "): " + avg + " ms");
            if (avg < best) { best = avg; bestIp = d[1]; bestHost = d[2]; }
        }
        if (bestIp != null) log("🏆 الأسرع: " + bestIp);
    }

    // ---------- تحليل الواي فاي ----------
    static int channelOf(int f) {
        if (f >= 2412 && f <= 2484) return f == 2484 ? 14 : (f - 2407) / 5;
        if (f >= 5000) return (f - 5000) / 5;
        return 0;
    }

    void analyze() {
        WifiInfo wi = wm.getConnectionInfo();
        if (wi == null || wi.getNetworkId() == -1) { log("غير متصل بواي فاي."); return; }
        int f = wi.getFrequency(), rssi = wi.getRssi();
        String q = rssi > -55 ? "ممتازة" : rssi > -67 ? "جيدة" : rssi > -80 ? "ضعيفة" : "ضعيفة جداً";
        log("الشبكة: " + wi.getSSID());
        log("التردد: " + f + " MHz (" + (f < 3000 ? "2.4G" : "5G") + ") - القناة " + channelOf(f));
        log("قوة الإشارة: " + rssi + " dBm (" + q + ")");
        log("سرعة الربط: " + wi.getLinkSpeed() + " Mbps");
        if (f < 3000 && Build.VERSION.SDK_INT >= 21 && wm.is5GHzBandSupported())
            log("💡 هاتفك يدعم 5GHz: إن كان مودمك يبثه فاتصل به لسرعة أعلى.");
        if (rssi <= -67) log("💡 الإشارة ضعيفة: قرّب المودم أو ضعه قرب نافذة ومرتفعاً.");

        wm.startScan();
        try { Thread.sleep(2500); } catch (Exception ignored) { }
        List<ScanResult> list;
        try { list = wm.getScanResults(); } catch (SecurityException e) { log("امنح التطبيق إذن الموقع لتحليل القنوات."); return; }
        if (list == null || list.isEmpty()) { log("لا نتائج مسح (فعّل الموقع GPS وامنح الإذن)."); return; }

        int bestCh = 1; double bestScore = Double.MAX_VALUE;
        int[] cands = {1, 6, 11};
        for (int c : cands) {
            double s = 0;
            for (ScanResult r : list) {
                if (r.frequency > 3000) continue;
                int ch = channelOf(r.frequency);
                if (Math.abs(ch - c) <= 2) s += (100 + r.level);
            }
            log("القناة " + c + ": ازدحام " + (int) s);
            if (s < bestScore) { bestScore = s; bestCh = c; }
        }
        log("🏆 أفضل قناة 2.4G: " + bestCh + " (غيّرها من صفحة المودم)");
    }

    // ---------- الروت ----------
    String su(String... cmds) {
        try {
            Process p = new ProcessBuilder("su").redirectErrorStream(true).start();
            DataOutputStream o = new DataOutputStream(p.getOutputStream());
            for (String c : cmds) o.writeBytes(c + "\n");
            o.writeBytes("exit\n");
            o.flush();
            BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            StringBuilder sb = new StringBuilder();
            String l;
            while ((l = r.readLine()) != null) sb.append(l).append("\n");
            p.waitFor();
            return sb.toString().trim();
        } catch (Exception e) {
            return null;
        }
    }

    boolean isRoot() {
        String r = su("id");
        return r != null && r.contains("uid=0");
    }

    void rootBoost() {
        if (!isRoot()) { log("❌ لا يوجد صلاحية روت. امنحها للتطبيق ثم أعد المحاولة."); return; }
        if (bestIp == null) dnsBench();
        String ip = bestIp != null ? bestIp : "1.1.1.1";
        String host = bestHost != null ? bestHost : "one.one.one.one";

        su("settings put global private_dns_mode hostname",
                "settings put global private_dns_specifier " + host);
        log("✔ DNS الخاص: " + host);

        su("iptables -t nat -D OUTPUT -p udp --dport 53 -j DNAT --to-destination " + ip + ":53 2>/dev/null",
                "iptables -t nat -A OUTPUT -p udp --dport 53 -j DNAT --to-destination " + ip + ":53",
                "iptables -t nat -D OUTPUT -p tcp --dport 53 -j DNAT --to-destination " + ip + ":53 2>/dev/null",
                "iptables -t nat -A OUTPUT -p tcp --dport 53 -j DNAT --to-destination " + ip + ":53");
        log("✔ تحويل طلبات DNS إلى " + ip);

        su("echo 16777216 > /proc/sys/net/core/rmem_max",
                "echo 16777216 > /proc/sys/net/core/wmem_max",
                "echo '4096 87380 16777216' > /proc/sys/net/ipv4/tcp_rmem",
                "echo '4096 65536 16777216' > /proc/sys/net/ipv4/tcp_wmem",
                "echo 1 > /proc/sys/net/ipv4/tcp_window_scaling",
                "echo 1 > /proc/sys/net/ipv4/tcp_sack",
                "echo 1 > /proc/sys/net/ipv4/tcp_timestamps",
                "echo bbr > /proc/sys/net/ipv4/tcp_congestion_control 2>/dev/null");
        log("✔ تحسين مخازن TCP (وBBR إن كان النواة تدعمه)");
        String cc = su("cat /proc/sys/net/ipv4/tcp_congestion_control");
        log("خوارزمية التحكم الحالية: " + cc);

        su("iw dev wlan0 set power_save off 2>/dev/null",
                "settings put global wifi_sleep_policy 2",
                "settings put global wifi_watchdog_poor_network_test_enabled 0");
        log("✔ إيقاف توفير الطاقة للواي فاي");
        log("ملاحظة: بعض التغييرات تزول بعد إعادة تشغيل الهاتف.");
    }

    void rootReset() {
        if (!isRoot()) { log("❌ لا يوجد روت."); return; }
        su("iptables -t nat -F OUTPUT",
                "settings put global private_dns_mode opportunistic");
        log("✔ أُلغي تحويل DNS وأُعيد DNS الخاص للوضع التلقائي.");
    }

    // ---------- صفحة المودم ----------
    void openModem() {
        int gw = wm.getDhcpInfo() != null ? wm.getDhcpInfo().gateway : 0;
        String ip = gw == 0 ? "192.168.1.1" :
                (gw & 0xff) + "." + ((gw >> 8) & 0xff) + "." + ((gw >> 16) & 0xff) + "." + ((gw >> 24) & 0xff);
        log("فتح صفحة المودم: http://" + ip);
        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("http://" + ip)));
    }
}