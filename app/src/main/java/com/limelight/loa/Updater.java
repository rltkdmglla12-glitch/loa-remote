package com.limelight.loa;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import android.widget.Toast;

import com.limelight.BuildConfig;
import com.limelight.LimeLog;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Looks for a newer release on GitHub and installs it from inside the app. Android itself
 * refuses any package that is not signed with the same key as the installed one.
 */
public class Updater {
    private static final String LATEST =
            "https://api.github.com/repos/" + BuildConfig.UPDATE_REPO + "/releases/latest";
    private static final String STATUS_ACTION = BuildConfig.APPLICATION_ID + ".UPDATE_STATUS";
    private static final long CHECK_EVERY_MS = 30 * 60 * 1000;

    private static class Release {
        String version, notes, url, sha256;
        long size;
    }

    private static long lastCheck;
    private static boolean busy;
    /** Chosen by the user, waiting for the "install from this app" permission. */
    private static Release awaitingPermission;

    /** Call when the start screen comes to the front. */
    public static void onResume(Activity activity) {
        if (busy) {
            return;
        }
        if (awaitingPermission != null) {
            Release r = awaitingPermission;
            awaitingPermission = null;
            if (mayInstall(activity)) {
                download(activity, r);
            }
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (lastCheck != 0 && now - lastCheck < CHECK_EVERY_MS) {
            return;
        }
        lastCheck = now;
        new Thread(() -> {
            try {
                Release r = fetchLatest();
                if (r != null && isNewer(r.version, BuildConfig.VERSION_NAME)) {
                    onUi(activity, () -> offer(activity, r));
                }
            } catch (IOException | JSONException e) {
                // Being offline must never get in the way of playing
                LimeLog.info("Update check failed: " + e.getMessage());
            }
        }, "UpdateCheck").start();
    }

    private static void onUi(Activity activity, Runnable r) {
        activity.runOnUiThread(() -> {
            if (!activity.isFinishing() && !activity.isDestroyed()) {
                r.run();
            }
        });
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "loa-remote");
        return c;
    }

    private static Release fetchLatest() throws IOException, JSONException {
        HttpURLConnection c = open(LATEST);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        try {
            if (c.getResponseCode() != 200) {
                throw new IOException("HTTP " + c.getResponseCode());
            }
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[8192];
                for (int n; (n = in.read(buf)) > 0; ) {
                    body.write(buf, 0, n);
                }
            }
            return parse(body.toString("UTF-8"));
        } finally {
            c.disconnect();
        }
    }

    private static Release parse(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        JSONArray assets = o.getJSONArray("assets");
        for (int i = 0; i < assets.length(); i++) {
            JSONObject a = assets.getJSONObject(i);
            String url = a.getString("browser_download_url");
            if (a.getString("name").endsWith(".apk") && url.startsWith("https://")) {
                Release r = new Release();
                r.version = o.getString("tag_name").replaceFirst("^v", "");
                r.notes = o.optString("body", "").trim();
                r.url = url;
                r.size = a.getLong("size");
                String digest = a.isNull("digest") ? "" : a.optString("digest", "");
                r.sha256 = digest.startsWith("sha256:") ? digest.substring(7) : null;
                return r;
            }
        }
        return null;
    }

    /** Compares versions such as 1.10.0 and 1.9.2 number by number. */
    static boolean isNewer(String candidate, String current) {
        String[] a = candidate.split("\\."), b = current.split("\\.");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = number(a, i), y = number(b, i);
            if (x != y) {
                return x > y;
            }
        }
        return false;
    }

    private static int number(String[] parts, int i) {
        try {
            return i < parts.length ? Integer.parseInt(parts[i].replaceAll("\\D.*$", "")) : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static void offer(Activity activity, Release r) {
        String text = "지금 " + BuildConfig.VERSION_NAME + " → 새 버전 " + r.version;
        if (!r.notes.isEmpty()) {
            text += "\n\n" + r.notes;
        }
        new AlertDialog.Builder(activity)
                .setTitle("새 버전이 있습니다")
                .setMessage(text)
                .setPositiveButton("업데이트", (d, w) -> {
                    if (mayInstall(activity)) {
                        download(activity, r);
                    } else {
                        askPermission(activity, r);
                    }
                })
                .setNegativeButton("나중에", null)
                .show();
    }

    private static boolean mayInstall(Context context) {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                || context.getPackageManager().canRequestPackageInstalls();
    }

    @SuppressLint("InlinedApi")
    private static void askPermission(Activity activity, Release r) {
        new AlertDialog.Builder(activity)
                .setTitle("설치 허용이 필요합니다")
                .setMessage("다음 화면에서 '이 출처 허용'을 켜고 돌아오면 업데이트를 시작합니다. 처음 한 번만 하면 됩니다.")
                .setPositiveButton("설정 열기", (d, w) -> {
                    awaitingPermission = r;
                    activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + activity.getPackageName())));
                })
                .setNegativeButton("취소", null)
                .show();
    }

    private static void download(Activity activity, Release r) {
        busy = true;
        AlertDialog progress = new AlertDialog.Builder(activity)
                .setTitle("업데이트 받는 중")
                .setMessage("0%")
                .setCancelable(false)
                .show();
        new Thread(() -> {
            File apk = new File(activity.getCacheDir(), "update.apk");
            String error = null;
            try {
                fetchApk(r, apk, pct -> onUi(activity, () -> progress.setMessage(pct + "%")));
                install(activity.getApplicationContext(), apk);
            } catch (IOException | NoSuchAlgorithmException | RuntimeException e) {
                LimeLog.warning("Update failed: " + e);
                error = "업데이트하지 못했습니다: " + e.getMessage();
            } finally {
                apk.delete();
                busy = false;
            }
            final String message = error;
            onUi(activity, () -> {
                progress.dismiss();
                if (message != null) {
                    Toast.makeText(activity, message, Toast.LENGTH_LONG).show();
                }
            });
        }, "UpdateDownload").start();
    }

    private interface Progress {
        void at(int percent);
    }

    private static void fetchApk(Release r, File to, Progress progress)
            throws IOException, NoSuchAlgorithmException {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        HttpURLConnection c = open(r.url);
        long got = 0;
        try {
            if (c.getResponseCode() != 200) {
                throw new IOException("HTTP " + c.getResponseCode());
            }
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(to)) {
                byte[] buf = new byte[65536];
                int shown = -1;
                for (int n; (n = in.read(buf)) > 0; ) {
                    out.write(buf, 0, n);
                    sha.update(buf, 0, n);
                    got += n;
                    int pct = (int) (got * 100 / Math.max(1, r.size));
                    if (pct != shown) {
                        shown = pct;
                        progress.at(pct);
                    }
                }
            }
        } finally {
            c.disconnect();
        }
        if (got != r.size) {
            throw new IOException("파일이 끝까지 받아지지 않았습니다");
        }
        if (r.sha256 != null) {
            StringBuilder hex = new StringBuilder();
            for (byte b : sha.digest()) {
                hex.append(String.format("%02x", b));
            }
            if (!r.sha256.equalsIgnoreCase(hex.toString())) {
                throw new IOException("받은 파일이 손상되었습니다");
            }
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private static void install(Context app, File apk) throws IOException {
        PackageInstaller installer = app.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(app.getPackageName());
        params.setSize(apk.length());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Android skips its own confirmation once this app has installed itself before
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        }

        BroadcastReceiver status = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                int code = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                if (code == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                    if (confirm != null) {
                        app.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    }
                    return;
                }
                app.unregisterReceiver(this);
                if (code != PackageInstaller.STATUS_SUCCESS && code != PackageInstaller.STATUS_FAILURE_ABORTED) {
                    Toast.makeText(app, "설치하지 못했습니다: "
                            + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE), Toast.LENGTH_LONG).show();
                }
            }
        };
        IntentFilter filter = new IntentFilter(STATUS_ACTION);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            app.registerReceiver(status, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            app.registerReceiver(status, filter);
        }

        int id = installer.createSession(params);
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream in = new FileInputStream(apk);
                 OutputStream out = session.openWrite("update", 0, apk.length())) {
                byte[] buf = new byte[65536];
                for (int n; (n = in.read(buf)) > 0; ) {
                    out.write(buf, 0, n);
                }
                session.fsync(out);
            }
            // The installer fills in the result, so this has to be mutable
            int flags = PendingIntent.FLAG_UPDATE_CURRENT
                    | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent done = PendingIntent.getBroadcast(app, id,
                    new Intent(STATUS_ACTION).setPackage(app.getPackageName()), flags);
            session.commit(done.getIntentSender());
        }
    }
}
