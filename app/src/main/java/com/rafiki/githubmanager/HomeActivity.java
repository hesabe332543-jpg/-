package com.rafiki.githubmanager;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public class HomeActivity extends Activity {
    private static final String API = "https://api.github.com";
    private static final int BG = Color.rgb(10, 17, 25);
    private static final int PANEL = Color.rgb(19, 31, 43);
    private static final int CYAN = Color.rgb(94, 226, 235);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TokenVault vault;
    private String token = "";
    private String selectedRepo = "";
    private TextView accountView;
    private TextView repoView;
    private TextView statusView;

    private interface Work { void run() throws Exception; }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        vault = new TokenVault(this);
        refreshLocalState();
        buildDashboard();
    }

    @Override protected void onResume() {
        super.onResume();
        refreshLocalState();
        updateLocalCards();
        verifyAccount();
    }

    private void refreshLocalState() {
        token = vault.read();
        selectedRepo = vault.readSelectedRepo();
    }

    private void buildDashboard() {
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(18), dp(20), dp(18), dp(28));
        root.setBackgroundColor(BG);
        scroll.addView(root);
        setContentView(scroll);

        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(18), dp(20), dp(18), dp(20));
        hero.setBackground(rounded(0xff123541, 0xff1c5661, 24));
        root.addView(hero, params(-1, -2, 0, 0, 0, 0));

        TextView brand = label("رفيقي GitHub", 27, 0xffe9feff, true);
        hero.addView(brand);
        TextView subtitle = label("مركز التحكم بمشاريعك — من هاتفك وبضغطة واحدة", 14, 0xffb9dce1, false);
        subtitle.setPadding(0, dp(5), 0, dp(12));
        hero.addView(subtitle);

        LinearLayout heroActions = new LinearLayout(this);
        heroActions.setOrientation(LinearLayout.HORIZONTAL);
        heroActions.setGravity(Gravity.CENTER_VERTICAL);
        hero.addView(heroActions);
        Button manage = smallButton("إدارة المشاريع");
        manage.setOnClickListener(v -> openManager());
        heroActions.addView(manage, new LinearLayout.LayoutParams(0, dp(46), 1));
        Button refresh = smallButton("تحديث الحالة");
        refresh.setOnClickListener(v -> verifyAccount());
        LinearLayout.LayoutParams refreshLp = new LinearLayout.LayoutParams(0, dp(46), 1);
        refreshLp.setMargins(dp(8), 0, 0, 0);
        heroActions.addView(refresh, refreshLp);

        addSection(root, "حسابك ومشروعك");
        LinearLayout accountCard = infoCard();
        accountView = label("جارٍ قراءة حالة الحساب…", 15, 0xffd7e8ed, true);
        repoView = label("", 13, 0xffa9bdc8, false);
        accountCard.addView(accountView);
        accountCard.addView(repoView);
        root.addView(accountCard);

        addSection(root, "إجراءات سريعة");
        addActionRow(root,
            "📦  نشر مشروع جديد",
            "إنشاء مستودع أو اختيار مستودع ثم رفع ZIP والملفات",
            "🌐  نشر موقع",
            "تفعيل GitHub Pages لمشروع الويب الثابت",
            v -> openManager(),
            v -> publishPages());

        addActionRow(root,
            "⚙️  حالة البناء",
            "عرض آخر عمليات GitHub Actions وإعادة تشغيل الفاشل",
            "⬇️  ملفات البناء",
            "عرض ملفات APK وملفات التنزيل الناتجة",
            v -> showWorkflowRuns(),
            v -> showLatestArtifacts());

        addActionRow(root,
            "🏷️  إنشاء إصدار",
            "إضافة Release ورابط نسخة المشروع",
            "🔎  فحص المشروع",
            "اكتشاف نوع المشروع والملفات الأساسية",
            v -> createRelease(),
            v -> inspectProject());

        addSection(root, "روابط المشروع المحدد");
        addActionRow(root,
            "🔗  فتح المستودع",
            "فتح المشروع مباشرة في GitHub",
            "📋  نسخ الرابط",
            "نسخ رابط المستودع لمشاركته",
            v -> openSelectedRepo(),
            v -> copySelectedRepo());

        addSection(root, "الحالة");
        LinearLayout statusCard = infoCard();
        statusView = label("جاهز. سجّل الدخول ثم اختر مستودعاً.", 13, 0xffb9cbd2, false);
        statusCard.addView(statusView);
        root.addView(statusCard);

        TextView note = label("ملاحظة: نشر الموقع يحتاج ملفات ويب جاهزة مثل index.html. بناء APK يحتاج ملف GitHub Actions مناسباً للمشروع. بعض الأدوات تتطلب صلاحيات Actions أو Pages أو Contents في مفتاح GitHub.", 12, 0xff8197a3, false);
        note.setPadding(dp(4), dp(16), dp(4), 0);
        root.addView(note);
    }

    private void updateLocalCards() {
        if (accountView == null) return;
        accountView.setText(token.isEmpty() ? "غير متصل — افتح إدارة المشاريع لتسجيل الدخول" : "تم العثور على جلسة GitHub محفوظة");
        repoView.setText(selectedRepo.isEmpty() ? "لم يتم اختيار مشروع بعد" : "المشروع المحدد: " + selectedRepo);
    }

    private void verifyAccount() {
        refreshLocalState();
        updateLocalCards();
        if (token.isEmpty()) {
            setStatus("سجّل الدخول من شاشة إدارة المشاريع أولاً.");
            return;
        }
        runWork(() -> {
            JSONObject me = request("GET", "/user", null);
            handler.post(() -> {
                accountView.setText("متصل بحساب: " + me.optString("login", "GitHub"));
                repoView.setText(selectedRepo.isEmpty() ? "اختر مشروعاً من إدارة المشاريع" : "المشروع المحدد: " + selectedRepo);
                setStatus("الاتصال بحساب GitHub يعمل.");
            });
        }, "تعذر التحقق من الحساب");
    }

    private void addSection(LinearLayout root, String title) {
        TextView t = label(title, 18, CYAN, true);
        t.setPadding(0, dp(20), 0, dp(9));
        root.addView(t);
    }

    private LinearLayout infoCard() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(12), dp(14), dp(12));
        box.setBackground(rounded(PANEL, 0xff263b4a, 18));
        return box;
    }

    private void addActionRow(LinearLayout root, String leftTitle, String leftDesc,
                              String rightTitle, String rightDesc,
                              View.OnClickListener left, View.OnClickListener right) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button a = actionButton(leftTitle, leftDesc, true);
        Button b = actionButton(rightTitle, rightDesc, false);
        row.addView(a, new LinearLayout.LayoutParams(0, dp(104), 1));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, dp(104), 1);
        bp.setMargins(dp(8), 0, 0, 0);
        row.addView(b, bp);
        a.setOnClickListener(left);
        b.setOnClickListener(right);
        root.addView(row);
    }

    private Button actionButton(String title, String desc, boolean primary) {
        Button b = new Button(this);
        b.setText(title + "\n" + desc);
        b.setTextSize(12);
        b.setAllCaps(false);
        b.setGravity(Gravity.CENTER);
        b.setTextColor(primary ? 0xffeaffff : 0xffd7e8ed);
        b.setPadding(dp(8), dp(6), dp(8), dp(6));
        b.setBackground(rounded(primary ? 0xff16424c : PANEL, 0xff294553, 18));
        return b;
    }

    private Button smallButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(13);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setBackground(rounded(0xff24606a, 0xff5bb9c0, 14));
        return b;
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.RIGHT);
        t.setTextDirection(View.TEXT_DIRECTION_RTL);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    private GradientDrawable rounded(int color, int stroke, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        d.setStroke(dp(1), stroke);
        return d;
    }

    private LinearLayout.LayoutParams params(int width, int height, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(width, height);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void setStatus(String message) {
        if (statusView != null) statusView.setText(message);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    private void runWork(Work work, String errorPrefix) {
        setStatus("جارٍ تنفيذ العملية…");
        new Thread(() -> {
            try {
                work.run();
            } catch (Exception e) {
                String message = errorPrefix + ": " + e.getMessage();
                handler.post(() -> {
                    setStatus(message);
                    toast(message);
                });
            }
        }).start();
    }

    private JSONObject request(String method, String path, JSONObject body) throws Exception {
        URL url = new URL(path.startsWith("https://") ? path : API + path);
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(25000);
        c.setReadTimeout(35000);
        c.setRequestProperty("User-Agent", "Rafiki-GitHub-Android/2.0");
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        if (!token.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + token);
        if (body != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            try (OutputStream out = c.getOutputStream()) {
                out.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
        }

        int code = c.getResponseCode();
        InputStream stream = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
        StringBuilder response = new StringBuilder();
        if (stream != null) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) response.append(line);
            }
        }
        c.disconnect();

        JSONObject json;
        try {
            json = response.length() == 0 ? new JSONObject() : new JSONObject(response.toString());
        } catch (Exception ignored) {
            json = new JSONObject();
        }
        if (code < 200 || code >= 300) {
            String message = json.optString("message", "HTTP " + code);
            throw new IOException(message + " (HTTP " + code + ")");
        }
        return json;
    }

    private JSONArray requestArray(String path) throws Exception {
        URL url = new URL(API + path);
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setRequestMethod("GET");
        c.setConnectTimeout(25000);
        c.setReadTimeout(35000);
        c.setRequestProperty("User-Agent", "Rafiki-GitHub-Android/2.0");
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        c.setRequestProperty("Authorization", "Bearer " + token);
        int code = c.getResponseCode();
        InputStream stream = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
        StringBuilder response = new StringBuilder();
        if (stream != null) {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) response.append(line);
            }
        }
        c.disconnect();
        if (code < 200 || code >= 300) throw new IOException("GitHub HTTP " + code + ": " + response);
        return new JSONArray(response.toString());
    }

    private boolean requireProject() {
        refreshLocalState();
        if (token.isEmpty()) {
            toast("افتح إدارة المشاريع وسجّل الدخول إلى GitHub أولاً.");
            return false;
        }
        if (selectedRepo.isEmpty() || !selectedRepo.contains("/")) {
            toast("اختر مستودعاً من شاشة إدارة المشاريع أولاً.");
            return false;
        }
        return true;
    }

    private String repoPath() {
        return "/repos/" + selectedRepo;
    }

    private void openManager() {
        startActivity(new Intent(this, MainActivity.class));
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            toast("تعذر فتح الرابط: " + e.getMessage());
        }
    }

    private void copyText(String value) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(ClipData.newPlainText("GitHub link", value));
        toast("تم نسخ الرابط.");
    }

    private void openSelectedRepo() {
        if (!requireProject()) return;
        openUrl("https://github.com/" + selectedRepo);
    }

    private void copySelectedRepo() {
        if (!requireProject()) return;
        copyText("https://github.com/" + selectedRepo);
    }

    private void publishPages() {
        if (!requireProject()) return;
        runWork(() -> {
            JSONObject repo = request("GET", repoPath(), null);
            String branch = repo.optString("default_branch", "main");
            String sourcePath = "/";
            try {
                request("GET", repoPath() + "/contents/index.html", null);
            } catch (IOException rootMissing) {
                try {
                    request("GET", repoPath() + "/contents/docs/index.html", null);
                    sourcePath = "/docs";
                } catch (IOException docsMissing) {
                    throw new IOException("لم أجد index.html في جذر المشروع أو مجلد docs. ارفع ملفات الموقع الجاهزة أولاً. مشاريع React/Vite تحتاج بناء مجلد dist أو إعداد Actions.");
                }
            }

            JSONObject source = new JSONObject();
            source.put("branch", branch);
            source.put("path", sourcePath);
            JSONObject body = new JSONObject();
            body.put("source", source);
            body.put("build_type", "legacy");
            body.put("https_enforced", true);

            String pageUrl = "";
            try {
                request("GET", repoPath() + "/pages", null);
                request("PUT", repoPath() + "/pages", body);
            } catch (IOException pageReadError) {
                if (pageReadError.getMessage() == null ||
                    (!pageReadError.getMessage().contains("404") &&
                     !pageReadError.getMessage().toLowerCase(Locale.ROOT).contains("not found"))) {
                    throw pageReadError;
                }
                request("POST", repoPath() + "/pages", body);
            }
            JSONObject page = request("GET", repoPath() + "/pages", null);
            pageUrl = page.optString("html_url", "");
            if (pageUrl.isEmpty()) {
                String[] names = selectedRepo.split("/", 2);
                pageUrl = "https://" + names[0] + ".github.io/" + names[1] + "/";
            }
            final String result = pageUrl;
            handler.post(() -> {
                setStatus("تم إعداد GitHub Pages. قد يحتاج الموقع قليلاً حتى يظهر.");
                new AlertDialog.Builder(this)
                    .setTitle("تم إعداد رابط الموقع")
                    .setMessage(result + "\n\nقد يستغرق أول نشر بعض الوقت.")
                    .setPositiveButton("فتح الموقع", (d, w) -> openUrl(result))
                    .setNegativeButton("نسخ الرابط", (d, w) -> copyText(result))
                    .show();
            });
        }, "تعذر نشر الموقع");
    }

    private void showWorkflowRuns() {
        if (!requireProject()) return;
        runWork(() -> {
            JSONObject response = request("GET", repoPath() + "/actions/runs?per_page=10", null);
            JSONArray runs = response.optJSONArray("workflow_runs");
            if (runs == null || runs.length() == 0) {
                handler.post(() -> {
                    setStatus("لا توجد عمليات بناء بعد لهذا المشروع.");
                    toast("لم أجد GitHub Actions runs لهذا المستودع.");
                });
                return;
            }
            handler.post(() -> showRunList(runs));
        }, "تعذر تحميل عمليات البناء — تحقق من صلاحية Actions");
    }

    private void showRunList(JSONArray runs) {
        String[] labels = new String[runs.length()];
        for (int i = 0; i < runs.length(); i++) {
            JSONObject run = runs.optJSONObject(i);
            if (run == null) continue;
            labels[i] = run.optString("name", "Workflow") + " — " +
                run.optString("status", "unknown") + " / " +
                run.optString("conclusion", "قيد التنفيذ") +
                "  (#" + run.optInt("run_number") + ")";
        }
        new AlertDialog.Builder(this)
            .setTitle("آخر عمليات البناء")
            .setItems(labels, (dialog, which) -> showRunDetails(runs.optJSONObject(which)))
            .setNegativeButton("إغلاق", null)
            .show();
    }

    private void showRunDetails(JSONObject run) {
        if (run == null) return;
        long id = run.optLong("id");
        String url = run.optString("html_url");
        String message = "الحالة: " + run.optString("status") +
            "\nالنتيجة: " + run.optString("conclusion", "لم تنتهِ بعد") +
            "\nالفرع: " + run.optString("head_branch") +
            "\nرقم التشغيل: " + run.optInt("run_number");
        AlertDialog.Builder dialog = new AlertDialog.Builder(this)
            .setTitle(run.optString("name", "تفاصيل البناء"))
            .setMessage(message)
            .setPositiveButton("فتح تفاصيل البناء", (d, w) -> openUrl(url))
            .setNegativeButton("ملفات البناء", (d, w) -> loadArtifacts(id));
        if ("failure".equals(run.optString("conclusion")) ||
            "cancelled".equals(run.optString("conclusion"))) {
            dialog.setNeutralButton("إعادة التشغيل", (d, w) -> rerun(id));
        }
        dialog.show();
    }

    private void rerun(long runId) {
        if (!requireProject()) return;
        runWork(() -> {
            request("POST", repoPath() + "/actions/runs/" + runId + "/rerun", new JSONObject());
            handler.post(() -> setStatus("أرسلنا طلب إعادة تشغيل البناء. افتح حالة البناء لمتابعته."));
        }, "تعذرت إعادة التشغيل — يحتاج المفتاح إلى Actions: write");
    }

    private void showLatestArtifacts() {
        if (!requireProject()) return;
        runWork(() -> {
            JSONObject response = request("GET", repoPath() + "/actions/runs?per_page=1", null);
            JSONArray runs = response.optJSONArray("workflow_runs");
            if (runs == null || runs.length() == 0) throw new IOException("لا توجد عمليات بناء.");
            long runId = runs.optJSONObject(0).optLong("id");
            loadArtifactsInBackground(runId);
        }, "تعذر العثور على ملفات البناء");
    }

    private void loadArtifacts(long runId) {
        if (!requireProject()) return;
        runWork(() -> loadArtifactsInBackground(runId), "تعذر تحميل ملفات البناء");
    }

    private void loadArtifactsInBackground(long runId) throws Exception {
        JSONObject response = request("GET", repoPath() + "/actions/runs/" + runId + "/artifacts", null);
        JSONArray artifacts = response.optJSONArray("artifacts");
        if (artifacts == null || artifacts.length() == 0) throw new IOException("لا توجد ملفات مرفقة بهذا التشغيل.");
        handler.post(() -> showArtifactList(artifacts));
    }

    private void showArtifactList(JSONArray artifacts) {
        String[] labels = new String[artifacts.length()];
        for (int i = 0; i < artifacts.length(); i++) {
            JSONObject artifact = artifacts.optJSONObject(i);
            labels[i] = artifact.optString("name", "Artifact") +
                (artifact.optBoolean("expired") ? " — منتهي" : " — جاهز للتنزيل");
        }
        new AlertDialog.Builder(this)
            .setTitle("ملفات البناء المتاحة")
            .setItems(labels, (dialog, which) -> {
                JSONObject item = artifacts.optJSONObject(which);
                String url = item.optString("archive_download_url");
                if (item.optBoolean("expired")) {
                    toast("انتهت صلاحية هذا الملف. أعد تشغيل البناء لإنشاء ملف جديد.");
                } else if (!url.isEmpty()) {
                    openUrl(url);
                }
            })
            .setNegativeButton("إغلاق", null)
            .show();
    }

    private void createRelease() {
        if (!requireProject()) return;
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(18), dp(8), dp(18), 0);
        EditText tag = new EditText(this);
        tag.setSingleLine(true);
        tag.setHint("رقم الإصدار مثلاً v1.0.0");
        EditText title = new EditText(this);
        title.setSingleLine(true);
        title.setHint("اسم الإصدار");
        form.addView(tag);
        form.addView(title);
        new AlertDialog.Builder(this)
            .setTitle("إنشاء إصدار جديد")
            .setView(form)
            .setPositiveButton("إنشاء", (dialog, which) -> {
                String tagName = tag.getText().toString().trim();
                String releaseName = title.getText().toString().trim();
                if (tagName.isEmpty()) {
                    toast("اكتب رقم الإصدار أولاً.");
                    return;
                }
                if (releaseName.isEmpty()) releaseName = tagName;
                final String finalName = releaseName;
                runWork(() -> {
                    JSONObject body = new JSONObject();
                    body.put("tag_name", tagName);
                    body.put("name", finalName);
                    body.put("generate_release_notes", true);
                    JSONObject result = request("POST", repoPath() + "/releases", body);
                    String url = result.optString("html_url", "https://github.com/" + selectedRepo + "/releases");
                    handler.post(() -> {
                        setStatus("تم إنشاء الإصدار " + tagName);
                        new AlertDialog.Builder(this)
                            .setTitle("الإصدار جاهز")
                            .setMessage(url)
                            .setPositiveButton("فتح", (d, w) -> openUrl(url))
                            .setNegativeButton("نسخ", (d, w) -> copyText(url))
                            .show();
                    });
                }, "تعذر إنشاء الإصدار — يحتاج المفتاح إلى Contents: write");
            })
            .setNegativeButton("إلغاء", null)
            .show();
    }

    private void inspectProject() {
        if (!requireProject()) return;
        runWork(() -> {
            JSONObject repo = request("GET", repoPath(), null);
            JSONArray files = requestArray(repoPath() + "/contents");
            StringBuilder names = new StringBuilder();
            boolean html = false, gradle = false, packageJson = false, workflow = false, python = false;
            for (int i = 0; i < files.length(); i++) {
                JSONObject file = files.optJSONObject(i);
                if (file == null) continue;
                String name = file.optString("name");
                if (names.length() > 0) names.append("\n");
                names.append("• ").append(name);
                if ("index.html".equalsIgnoreCase(name)) html = true;
                if ("build.gradle".equals(name) || "settings.gradle".equals(name) || "gradlew".equals(name)) gradle = true;
                if ("package.json".equals(name)) packageJson = true;
                if (".github".equals(name)) workflow = true;
                if ("requirements.txt".equals(name) || "pyproject.toml".equals(name)) python = true;
            }
            StringBuilder type = new StringBuilder();
            if (html) type.append("موقع HTML ثابت. ");
            if (gradle) type.append("مشروع Android/Gradle. ");
            if (packageJson) type.append("مشروع JavaScript/Node. ");
            if (python) type.append("مشروع Python. ");
            if (workflow) type.append("يوجد مجلد إعدادات GitHub. ");
            if (type.length() == 0) type.append("نوع المشروع غير واضح من الملفات الرئيسية.");
            String message = "النوع المحتمل: " + type +
                "\nالفرع الافتراضي: " + repo.optString("default_branch", "main") +
                "\n\nملفات الجذر:\n" + names;
            handler.post(() -> {
                setStatus("اكتمل فحص الملفات الرئيسية للمشروع.");
                new AlertDialog.Builder(this)
                    .setTitle("نتيجة الفحص الأولي")
                    .setMessage(message)
                    .setPositiveButton("إدارة المشروع", (d, w) -> openManager())
                    .setNegativeButton("إغلاق", null)
                    .show();
            });
        }, "تعذر فحص المشروع");
    }
}
