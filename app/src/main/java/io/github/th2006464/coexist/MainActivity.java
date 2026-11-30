package io.github.th2006464.coexist;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class MainActivity extends Activity {
    private static final int PICK = 1;
    private static final int SAVE = 2;
    private static final int ALLOW_INSTALL = 3;
    private static final String KEY = "coexist-output";
    private static final String MIME = "application/vnd.android.package-archive";
    private static final int INK = 0xff16372f;
    private static final int GREEN = 0xff0a5145;
    private static final int MUTED = 0xff52665f;
    private File result;
    private String suggestedName;
    private Button apps;
    private Button files;
    private Button save;
    private Button install;
    private TextView status;
    private ProgressBar progress;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(GREEN);
        getWindow().setNavigationBarColor(GREEN);
        result = new File(getFilesDir(), InstallApkProvider.APK_FILE);
        suggestedName = getPreferences(MODE_PRIVATE).getString("filename", "共存版.apk");
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(24), dp(36), dp(24), dp(24));
        column.setBackgroundColor(0xffeff5f0);
        scroll.addView(column);
        setContentView(scroll);

        TextView title = text("共存包安装器", 30, INK);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        column.addView(title);
        TextView description = text("选择一个应用，生成可以和原版同时安装的 APK。", 16, MUTED);
        add(column, description, 12);
        apps = button("选择已安装应用", true);
        add(column, apps, 28);
        apps.setOnClickListener(v -> showApps());

        files = button("从文件选择 APK", false);
        add(column, files, 10);
        files.setOnClickListener(v -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), PICK));

        status = text(result.isFile() ? "已生成 " + suggestedName : "支持完整的单体 APK。", 15, MUTED);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(column, status, 24);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setIndeterminateTintList(ColorStateList.valueOf(GREEN));
        progress.setVisibility(View.GONE);
        add(column, progress, 10);

        install = button("直接安装", true);
        add(column, install, 12);
        install.setEnabled(result.isFile());
        install.setOnClickListener(v -> installResult(true));

        save = button("保存共存版 APK", false);
        add(column, save, 12);
        save.setEnabled(result.isFile());
        save.setOnClickListener(v -> startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType(MIME)
                .putExtra(Intent.EXTRA_TITLE, suggestedName), SAVE));
        add(column, text("共存包使用本机生成的签名。依赖原签名、固定包名或拆分包的应用可能无法运行。", 14, MUTED), 22);
    }

    private void installResult(boolean canRequestPermission) {
        if (!result.isFile()) return;
        try {
            if (!getPackageManager().canRequestPackageInstalls()) {
                if (canRequestPermission) {
                    startActivityForResult(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.fromParts("package", getPackageName(), null)), ALLOW_INSTALL);
                } else {
                    status.setText("允许此来源安装应用后即可直接安装。也可以保存 APK。");
                }
                return;
            }
            Uri uri = InstallApkProvider.uri(getPackageName());
            Intent intent = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, MIME)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.setClipData(ClipData.newRawUri("共存版 APK", uri));
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            status.setText("无法打开系统安装界面，请保存 APK 后从文件管理器安装。");
        }
    }

    private void showApps() {
        PackageManager pm = getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ApplicationInfo> installed = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ResolveInfo entry : pm.queryIntentActivities(launcher, 0)) {
            ApplicationInfo info = entry.activityInfo.applicationInfo;
            if (!info.packageName.equals(getPackageName()) && seen.add(info.packageName)) installed.add(info);
        }
        installed.sort(new ApplicationInfo.DisplayNameComparator(pm));
        if (installed.isEmpty()) {
            status.setText("没有可选择的应用，请从文件选择 APK。");
            return;
        }
        ArrayAdapter<String> names = new ArrayAdapter<>(this, android.R.layout.select_dialog_item);
        for (ApplicationInfo info : installed) {
            names.add(pm.getApplicationLabel(info) + "\n" + info.packageName
                    + (info.splitSourceDirs == null ? "" : " · 拆分 APK"));
        }
        new AlertDialog.Builder(this).setTitle("选择已安装应用").setNegativeButton("取消", null)
                .setAdapter(names, (d, i) -> {
                    ApplicationInfo info = installed.get(i);
                    if (info.splitSourceDirs != null && info.splitSourceDirs.length > 0) {
                        status.setText("该应用使用拆分 APK。可尝试选择可信来源提供的完整单体 APK。");
                    } else {
                        generate(new File(info.sourceDir), null, pm.getApplicationLabel(info).toString());
                    }
                }).show();
    }

    @Override protected void onActivityResult(int request, int code, Intent data) {
        super.onActivityResult(request, code, data);
        if (request == ALLOW_INSTALL) {
            installResult(false);
            return;
        }
        if (code != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (request == PICK) generate(null, uri, null);
        if (request == SAVE) {
            busy(true, "正在保存…");
            new Thread(() -> {
                String message;
                try (InputStream in = new FileInputStream(result);
                     OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                    if (out == null) throw new IOException("无法写入所选位置。");
                    copy(in, out);
                    message = "已保存 " + suggestedName + "。可从文件管理器打开并安装。";
                } catch (IOException | SecurityException e) {
                    message = "保存失败：" + error(e);
                }
                String done = message;
                runOnUiThread(() -> busy(false, done));
            }, "apk-export").start();
        }
    }

    private void generate(File installed, Uri uri, String installedLabel) {
        busy(true, "正在生成并验证签名…");
        new Thread(() -> {
            File imported = null;
            File pending = null;
            String message;
            try {
                File source = installed;
                String label = installedLabel;
                if (uri != null) {
                    imported = File.createTempFile("source-", ".apk", getCacheDir());
                    try (InputStream in = getContentResolver().openInputStream(uri);
                         OutputStream out = new FileOutputStream(imported)) {
                        if (in == null) throw new IOException("无法读取所选文件。");
                        copy(in, out);
                    }
                    source = imported;
                    PackageManager pm = getPackageManager();
                    PackageInfo info = pm.getPackageArchiveInfo(source.getPath(), 0);
                    if (info == null || info.applicationInfo == null) {
                        throw new IOException("无法解析 APK。请选择完整的单体 APK。");
                    }
                    info.applicationInfo.sourceDir = source.getPath();
                    info.applicationInfo.publicSourceDir = source.getPath();
                    label = pm.getApplicationLabel(info.applicationInfo).toString();
                }
                String outputLabel = label + " · 共存版";
                pending = File.createTempFile("pending-", ".apk", getFilesDir());
                KeyStore.Entry entry = signingKey();
                KeyStore.PrivateKeyEntry signing = (KeyStore.PrivateKeyEntry) entry;
                CloneApk.build(source, pending, getCacheDir(), outputLabel,
                        (PrivateKey) signing.getPrivateKey(), (X509Certificate) signing.getCertificate());
                android.system.Os.rename(pending.getPath(), result.getPath());
                suggestedName = outputLabel.replaceAll("[/\\\\:*?\"<>|\\p{Cntrl}]", "_") + ".apk";
                getPreferences(MODE_PRIVATE).edit().putString("filename", suggestedName).apply();
                message = "已生成 " + suggestedName;
            } catch (Exception e) {
                android.util.Log.e("ApkCoexist", "Build failed", e);
                message = "生成失败：" + error(e);
            } finally {
                if (pending != null) pending.delete();
                if (imported != null) imported.delete();
            }
            String done = message;
            runOnUiThread(() -> busy(false, done));
        }, "apk-build").start();
    }

    private KeyStore.Entry signingKey() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (!store.containsAlias(KEY)) {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA", "AndroidKeyStore");
            generator.initialize(new KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_SIGN
                    | KeyProperties.PURPOSE_VERIFY)
                    .setKeySize(2048)
                    .setDigests(KeyProperties.DIGEST_SHA1, KeyProperties.DIGEST_SHA256,
                            KeyProperties.DIGEST_SHA384, KeyProperties.DIGEST_SHA512)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1,
                            KeyProperties.SIGNATURE_PADDING_RSA_PSS)
                    .build());
            generator.generateKeyPair();
        }
        return store.getEntry(KEY, null);
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        long total = 0;
        byte[] buffer = new byte[65536];
        int count;
        while ((count = in.read(buffer)) != -1) {
            total += count;
            if (total > 1024L * 1024 * 1024) throw new IOException("APK 大小超过 1 GB。");
            out.write(buffer, 0, count);
        }
    }

    private static String error(Exception e) {
        return e.getLocalizedMessage() == null ? e.getClass().getSimpleName() : e.getLocalizedMessage();
    }

    private void busy(boolean active, String message) {
        status.setText(message);
        apps.setEnabled(!active);
        files.setEnabled(!active);
        save.setEnabled(!active && result.isFile());
        install.setEnabled(!active && result.isFile());
        progress.setVisibility(active ? View.VISIBLE : View.GONE);
    }

    private void add(LinearLayout column, View view, int topMargin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(topMargin);
        column.addView(view, params);
    }

    private TextView text(String label, int size, int color) {
        TextView view = new TextView(this);
        view.setText(label);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setLineSpacing(dp(3), 1);
        return view;
    }

    private Button button(String label, boolean primary) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(label);
        button.setTextSize(16);
        button.setMinimumHeight(dp(54));
        button.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}},
                new int[]{MUTED, primary ? Color.WHITE : GREEN}));
        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(12));
        background.setColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}},
                new int[]{0xffd9e4db, primary ? GREEN : 0xffdcece4}));
        button.setBackground(background);
        return button;
    }

    private int dp(int units) {
        return Math.round(units * getResources().getDisplayMetrics().density);
    }
}
