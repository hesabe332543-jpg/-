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
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.HashMap;
import java.util.Map;

public class HomeActivity extends Activity {
    private static final String API = "https://api.github.com";
    private static final int REQUEST_SAVE_DOWNLOAD = 73;
    private String pendingDownloadApiPath = "";
    private String pendingDownloadName = "";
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
        LinearLayout.LayoutParams actionLp = new LinearLayout.LayoutParams(0, dp(46), 1);
        heroActions.addView(manage, actionLp);
        Button refresh = smallButton("تحديث");
        refresh.setOnClickListener(v -> verifyAccount());
        LinearLayout.LayoutParams refreshLp = new LinearLayout.LayoutParams(0, dp(46), 1);
        refreshLp.setMargins(dp(6), 0, 0, 0);
        heroActions.addView(refresh, refreshLp);
        Button settings = smallButton("⚙ الإعدادات");
        settings.setOnClickListener(v -> openSettings());
        LinearLayout.LayoutParams settingsLp = new LinearLayout.LayoutParams(0, dp(46), 1);
        settingsLp.setMargins(dp(6), 0, 0, 0);
        heroActions.addView(settings, settingsLp);

        addSection(root, "حسابك ومشروعك");
        LinearLayout accountCard = infoCard();
        accountView = label("جارٍ قراءة حالة الحساب…", 15, 0xffd7e8ed, true);
        repoView = label("", 13, 0xffa9bdc8, false);
        accountCard.addView(accountView);
        accountCard.addView(repoView);
        root.addView(accountCard);

        addSection(root, "إجراءات سريعة");
        addActionRow(root,
            "📚  اختيار المستودع",
            "التبديل بين مشاريعك الخاصة والعامة",
            "🌿  فرع العمل",
            "اختيار الفرع الذي ستعمل عليه الأدوات",
            v -> chooseRepository(),
            v -> chooseBranch());

        addActionRow(root,
            "🗂  ملفات المشروع",
            "استعراض الملفات وتعديل النصوص أو حذفها",
            "▶️  تشغيل سير العمل",
            "بدء بناء أو نشر من GitHub Actions",
            v -> browseFiles(""),
            v -> dispatchWorkflow());

        addActionRow(root,
            "📥  تنزيل نسخة ZIP",
            "حفظ نسخة كاملة من المشروع على الهاتف",
            "📝  إنشاء ملف",
            "إضافة ملف نصي جديد مباشرة إلى المستودع",
            v -> downloadRepositoryArchive(),
            v -> createFile());

        addActionRow(root,
            "🧩  المشكلات",
            "عرض المشكلات المفتوحة ومتابعتها",
            "✍️  إنشاء مشكلة",
            "كتابة Issue جديد من داخل التطبيق",
            v -> listCollaborationItems(false),
            v -> createIssue());

        addActionRow(root,
            "🔀  طلبات السحب",
            "استعراض طلبات Pull Requests المفتوحة",
            "🚀  الإصدارات",
            "عرض إصدارات المشروع وروابطها",
            v -> listCollaborationItems(true),
            v -> listReleases());

        addActionRow(root,
            "🔀  إنشاء طلب سحب",
            "فتح Pull Request بين فرعين",
            "🧾  سجل التغييرات",
            "عرض آخر commits وروابطها",
            v -> createPullRequest(),
            v -> showCommitHistory());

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
        accountView.setText(token.isEmpty() ? "غير متصل — لا توجد جلسة دخول محفوظة" : "توجد جلسة محفوظة — لم يتم التحقق من صلاحيتها بعد");
        if (selectedRepo.isEmpty()) {
            repoView.setText("لم يتم اختيار مشروع بعد");
        } else {
            String activeBranch = getSharedPreferences("project_prefs", MODE_PRIVATE)
                .getString("branch:" + selectedRepo, "الفرع الافتراضي");
            repoView.setText("المشروع: " + selectedRepo + "\\nفرع العمل: " + activeBranch);
        }
    }

    private void verifyAccount() {
        refreshLocalState();
        updateLocalCards();
        if (token.isEmpty()) {
            accountView.setText("غير متصل — لا توجد جلسة دخول محفوظة");
            setStatus("سجّل الدخول من صفحة الإعدادات أولاً.");
            return;
        }
        accountView.setText("جارٍ اختبار الاتصال الحقيقي بحساب GitHub…");
        setStatus("يتم الآن إرسال طلب موثّق إلى GitHub للتحقق من الحساب.");
        new Thread(() -> {
            try {
                // /user is an authenticated endpoint: a successful response proves
                // that GitHub accepted the saved credential and identifies its owner.
                JSONObject me = request("GET", "/user", null);
                String login = me.optString("login", "");
                if (login.isEmpty()) throw new IOException("لم يرجع GitHub اسم الحساب.");
                handler.post(() -> {
                    accountView.setText("متصل فعلياً بحساب GitHub: @" + login);
                    repoView.setText(selectedRepo.isEmpty()
                        ? "الاتصال موثّق. اختر مستودعاً من إدارة المشاريع."
                        : "المستودع المحدد: " + selectedRepo);
                    setStatus("نجح اختبار الاتصال الحقيقي. GitHub أكد هوية الحساب @" + login + ".");
                });
            } catch (Exception e) {
                String message = friendlyError("فشل الاتصال الفعلي بحساب GitHub", e);
                handler.post(() -> {
                    accountView.setText("فشل الاتصال الفعلي — لم يتم تأكيد الحساب");
                    repoView.setText("قد تكون الجلسة منتهية أو المفتاح غير صحيح أو لا يوجد إنترنت.");
                    setStatus(message);
                    toast(message);
                });
            }
        }).start();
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
        View a = actionCard(leftTitle, leftDesc, true, left);
        View b = actionCard(rightTitle, rightDesc, false, right);
        row.addView(a, new LinearLayout.LayoutParams(0, dp(112), 1));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(0, dp(112), 1);
        bp.setMargins(dp(8), 0, 0, 0);
        row.addView(b, bp);
        root.addView(row);
    }

    private View actionCard(String title, String description, boolean primary,
                            View.OnClickListener listener) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.setBackground(rounded(primary ? 0xff153943 : PANEL, 0xff294b59, 18));
        card.setClickable(true);
        card.setFocusable(true);
        TextView heading = label(title, 14, primary ? 0xffdffeff : 0xffe5f0f4, true);
        TextView detail = label(description, 11, 0xff9db3bd, false);
        detail.setPadding(0, dp(5), 0, 0);
        card.addView(heading);
        card.addView(detail);
        card.setOnClickListener(listener);
        return card;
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
                String message = friendlyError(errorPrefix, e);
                handler.post(() -> {
                    setStatus(message);
                    toast(message);
                });
            }
        }).start();
    }

    private String friendlyError(String prefix, Exception error) {
        String detail = error.getMessage() == null ? "" : error.getMessage();
        String lower = detail.toLowerCase(Locale.ROOT);
        if (lower.contains("http 401") || lower.contains("bad credentials")) {
            return prefix + ": انتهت صلاحية الاتصال أو أن المفتاح غير صحيح. أعد تسجيل الدخول أو حدّث PAT.";
        }
        if (lower.contains("http 403") || lower.contains("resource not accessible by integration") ||
            lower.contains("must have admin rights")) {
            if (lower.contains("rate limit")) {
                return prefix + ": وصل الحساب إلى حد طلبات GitHub المؤقت. جرّب لاحقاً.";
            }
            return prefix + ": صلاحية GitHub المطلوبة غير متاحة لهذا المستودع. راجع Permissions للمفتاح أو صلاحيات حسابك. التفاصيل: " + detail;
        }
        if (lower.contains("http 404")) {
            return prefix + ": لم يعثر GitHub على العنصر، أو لا يملك الاتصال صلاحية رؤيته. التفاصيل: " + detail;
        }
        if (lower.contains("http 409") || lower.contains("http 422")) {
            return prefix + ": تعارض في البيانات أو الفرع أو الملف. حدّث بيانات المشروع ثم أعد المحاولة. التفاصيل: " + detail;
        }
        return prefix + (detail.isEmpty() ? "" : ": " + detail);
    }

    private JSONObject request(String method, String path, JSONObject body) throws Exception {
        return request(method, path, body, true);
    }

    private JSONObject request(String method, String path, JSONObject body, boolean mayRefresh) throws Exception {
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
        if (code == 401 && mayRefresh && !vault.readRefreshToken().isEmpty()) {
            refreshOAuthToken();
            return request(method, path, body, false);
        }
        if (code < 200 || code >= 300) {
            String message = json.optString("message", "HTTP " + code);
            throw new IOException(message + " (HTTP " + code + ")");
        }
        return json;
    }

    private synchronized void refreshOAuthToken() throws Exception {
        String refresh = vault.readRefreshToken();
        if (refresh.isEmpty()) throw new IOException("انتهت جلسة GitHub. سجّل الدخول مجدداً.");
        Map<String, String> params = new HashMap<>();
        params.put("client_id", vault.readClientId());
        params.put("client_secret", vault.readClientSecret());
        params.put("grant_type", "refresh_token");
        params.put("refresh_token", refresh);
        JSONObject result = formPost("https://github.com/login/oauth/access_token", params);
        String access = result.optString("access_token", "");
        if (access.isEmpty()) throw new IOException(result.optString("error_description", "تعذر تجديد جلسة GitHub."));
        vault.save(access);
        token = access;
        String nextRefresh = result.optString("refresh_token", refresh);
        if (!nextRefresh.isEmpty()) vault.saveRefreshToken(nextRefresh);
        long seconds = result.optLong("expires_in", 0);
        vault.saveExpiresAt(seconds > 0 ? System.currentTimeMillis() + seconds * 1000L : 0L);
    }

    private JSONObject formPost(String urlText, Map<String, String> params) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(urlText).openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setConnectTimeout(20000);
        c.setReadTimeout(25000);
        c.setRequestProperty("User-Agent", "Rafiki-GitHub-Android/2.1");
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=utf-8");
        StringBuilder encoded = new StringBuilder();
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (encoded.length() > 0) encoded.append("&");
            encoded.append(URLEncoder.encode(entry.getKey(), "UTF-8"))
                .append("=")
                .append(URLEncoder.encode(entry.getValue(), "UTF-8"));
        }
        try (OutputStream out = c.getOutputStream()) {
            out.write(encoded.toString().getBytes(StandardCharsets.UTF_8));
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
        JSONObject json = response.length() == 0 ? new JSONObject() : new JSONObject(response.toString());
        if (code < 200 || code >= 300) {
            throw new IOException(json.optString("error_description", "OAuth HTTP " + code));
        }
        return json;
    }

    private JSONArray requestArray(String path) throws Exception {
        return requestArray(path, true);
    }

    private JSONArray requestArray(String path, boolean mayRefresh) throws Exception {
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
        if (code == 401 && mayRefresh && !vault.readRefreshToken().isEmpty()) {
            refreshOAuthToken();
            return requestArray(path, false);
        }
        if (code < 200 || code >= 300) throw new IOException("GitHub HTTP " + code + ": " + response);
        return new JSONArray(response.toString());
    }

    private boolean requireProject() {
        refreshLocalState();
        if (token.isEmpty()) {
            toast("افتح الإعدادات واتصل بحساب GitHub أولاً.");
            openSettings();
            return false;
        }
        if (selectedRepo.isEmpty() || !selectedRepo.contains("/")) {
            toast("اختر مستودعاً أولاً. سأفتح شاشة إدارة المشاريع.");
            openManager();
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

    private void openSettings() {
        startActivity(new Intent(this, SettingsActivity.class));
    }
    private void listCollaborationItems(boolean pullRequests) {
        if (!requireProject()) return;
        runWork(() -> {
            String endpoint = pullRequests
                ? repoPath() + "/pulls?state=open&per_page=100"
                : repoPath() + "/issues?state=open&per_page=100";
            JSONArray raw = requestArray(endpoint);
            JSONArray filtered = new JSONArray();
            for (int i = 0; i < raw.length(); i++) {
                JSONObject item = raw.optJSONObject(i);
                if (item == null) continue;
                boolean isPull = item.has("pull_request");
                if (isPull == pullRequests) filtered.put(item);
            }
            String[] labels = new String[filtered.length()];
            for (int i = 0; i < filtered.length(); i++) {
                JSONObject item = filtered.optJSONObject(i);
                labels[i] = "#" + item.optInt("number") + "  " + item.optString("title");
            }
            handler.post(() -> {
                if (filtered.length() == 0) {
                    toast(pullRequests ? "لا توجد طلبات سحب مفتوحة." : "لا توجد مشكلات مفتوحة.");
                    return;
                }
                new AlertDialog.Builder(this)
                    .setTitle(pullRequests ? "طلبات السحب المفتوحة" : "المشكلات المفتوحة")
                    .setItems(labels, (dialog, which) -> showCollaborationItem(
                        filtered.optJSONObject(which), pullRequests))
                    .setNegativeButton("إغلاق", null)
                    .show();
            });
        }, pullRequests ? "تعذر تحميل طلبات السحب" : "تعذر تحميل المشكلات");
    }

    private void showCollaborationItem(JSONObject item, boolean pullRequest) {
        if (item == null) return;
        int number = item.optInt("number");
        boolean open = "open".equals(item.optString("state"));
        String title = item.optString("title");
        String body = item.optString("body", "");
        if (body.length() > 1800) body = body.substring(0, 1800) + "…";
        String message = "#" + number + " • " + (open ? "مفتوحة" : "مغلقة") +
            "\n\n" + (body.isEmpty() ? "لا يوجد وصف." : body);
        AlertDialog.Builder dialog = new AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("فتح في GitHub", (d, w) -> openUrl(item.optString("html_url")))
            .setNegativeButton("إغلاق", null);
        dialog.setNeutralButton(open ? "إغلاق العنصر" : "إعادة فتحه", (d, w) ->
            runWork(() -> {
                JSONObject update = new JSONObject();
                update.put("state", open ? "closed" : "open");
                request("PATCH", repoPath() + (pullRequest ? "/pulls/" : "/issues/") + number, update);
                handler.post(() -> setStatus((open ? "تم إغلاق #" : "تمت إعادة فتح #") + number));
            }, "تعذر تحديث الحالة — تحقق من صلاحية Issues أو Pull requests: write"));
        dialog.show();
    }

    private void createIssue() {
        if (!requireProject()) return;
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(14), dp(8), dp(14), 0);
        EditText title = new EditText(this);
        title.setSingleLine(true);
        title.setHint("عنوان المشكلة");
        EditText body = new EditText(this);
        body.setHint("اشرح المشكلة أو المطلوب");
        body.setGravity(Gravity.TOP | Gravity.RIGHT);
        body.setMinLines(5);
        body.setMaxLines(10);
        form.addView(title);
        form.addView(body);
        new AlertDialog.Builder(this)
            .setTitle("إنشاء مشكلة جديدة")
            .setView(form)
            .setPositiveButton("نشر المشكلة", (dialog, which) -> {
                String issueTitle = title.getText().toString().trim();
                String issueBody = body.getText().toString().trim();
                if (issueTitle.isEmpty()) {
                    toast("اكتب عنوان المشكلة أولاً.");
                    return;
                }
                runWork(() -> {
                    JSONObject payload = new JSONObject();
                    payload.put("title", issueTitle);
                    payload.put("body", issueBody);
                    JSONObject created = request("POST", repoPath() + "/issues", payload);
                    String url = created.optString("html_url", "");
                    handler.post(() -> {
                        setStatus("تم إنشاء المشكلة #" + created.optInt("number"));
                        if (!url.isEmpty()) openUrl(url);
                    });
                }, "تعذر إنشاء المشكلة — تحتاج Issues: write");
            })
            .setNegativeButton("إلغاء", null)
            .show();
    }


    private void createPullRequest() {
        if (!requireProject()) return;
        runWork(() -> {
            JSONObject repository = request("GET", repoPath(), null);
            String defaultBranch = repository.optString("default_branch", "main");
            String currentBranch = branchForProject();
            handler.post(() -> {
                LinearLayout form = new LinearLayout(this);
                form.setOrientation(LinearLayout.VERTICAL);
                form.setPadding(dp(14), dp(8), dp(14), 0);
                EditText title = new EditText(this);
                title.setSingleLine(true);
                title.setHint("عنوان طلب السحب");
                EditText head = new EditText(this);
                head.setSingleLine(true);
                head.setText(currentBranch);
                head.setHint("فرع التعديلات (head)");
                EditText base = new EditText(this);
                base.setSingleLine(true);
                base.setText(defaultBranch);
                base.setHint("الفرع المستهدف (base)");
                EditText body = new EditText(this);
                body.setHint("وصف التغييرات (اختياري)");
                body.setGravity(Gravity.TOP | Gravity.RIGHT);
                body.setMinLines(4);
                body.setMaxLines(8);
                form.addView(title);
                form.addView(head);
                form.addView(base);
                form.addView(body);
                new AlertDialog.Builder(this)
                    .setTitle("إنشاء Pull Request")
                    .setView(form)
                    .setPositiveButton("إنشاء الطلب", (dialog, which) -> {
                        String prTitle = title.getText().toString().trim();
                        String prHead = head.getText().toString().trim();
                        String prBase = base.getText().toString().trim();
                        String prBody = body.getText().toString().trim();
                        if (prTitle.isEmpty() || prHead.isEmpty() || prBase.isEmpty()) {
                            toast("أكمل العنوان والفرعين أولاً.");
                            return;
                        }
                        if (prHead.equals(prBase)) {
                            toast("اختر فرعين مختلفين.");
                            return;
                        }
                        runWork(() -> {
                            JSONObject payload = new JSONObject();
                            payload.put("title", prTitle);
                            payload.put("head", prHead);
                            payload.put("base", prBase);
                            payload.put("body", prBody);
                            JSONObject result = request("POST", repoPath() + "/pulls", payload);
                            String url = result.optString("html_url", "");
                            handler.post(() -> {
                                setStatus("تم إنشاء Pull Request #" + result.optInt("number"));
                                if (!url.isEmpty()) {
                                    new AlertDialog.Builder(this)
                                        .setTitle("طلب السحب جاهز")
                                        .setMessage(url)
                                        .setPositiveButton("فتح", (d, w) -> openUrl(url))
                                        .setNegativeButton("نسخ الرابط", (d, w) -> copyText(url))
                                        .show();
                                }
                            });
                        }, "تعذر إنشاء طلب السحب — تحتاج Pull requests: write");
                    })
                    .setNegativeButton("إلغاء", null)
                    .show();
            });
        }, "تعذر تحميل إعدادات الفروع");
    }

    private void showCommitHistory() {
        if (!requireProject()) return;
        runWork(() -> {
            String branch = branchForProject();
            JSONArray commits = requestArray(repoPath() + "/commits?per_page=30&sha=" +
                URLEncoder.encode(branch, "UTF-8"));
            String[] labels = new String[commits.length()];
            for (int i = 0; i < commits.length(); i++) {
                JSONObject item = commits.optJSONObject(i);
                JSONObject commit = item.optJSONObject("commit");
                String message = commit == null ? "Commit" : commit.optString("message", "Commit");
                int newline = message.indexOf("\n");
                if (newline >= 0) message = message.substring(0, newline);
                if (message.length() > 70) message = message.substring(0, 67) + "…";
                labels[i] = item.optString("sha").substring(0, Math.min(7, item.optString("sha").length())) +
                    "  •  " + message;
            }
            handler.post(() -> {
                if (commits.length() == 0) {
                    toast("لا يوجد سجل تغييرات لهذا الفرع.");
                    return;
                }
                new AlertDialog.Builder(this)
                    .setTitle("آخر التغييرات — " + branch)
                    .setItems(labels, (dialog, which) -> {
                        JSONObject item = commits.optJSONObject(which);
                        JSONObject commit = item.optJSONObject("commit");
                        JSONObject author = commit == null ? null : commit.optJSONObject("author");
                        String details = "الكاتب: " + (author == null ? "غير معروف" : author.optString("name")) +
                            "\nالتاريخ: " + (author == null ? "" : author.optString("date")) +
                            "\n\n" + (commit == null ? "" : commit.optString("message"));
                        new AlertDialog.Builder(this)
                            .setTitle("Commit " + item.optString("sha").substring(0, 7))
                            .setMessage(details)
                            .setPositiveButton("فتح التغيير", (d, w) -> openUrl(item.optString("html_url")))
                            .setNegativeButton("إغلاق", null)
                            .show();
                    })
                    .setNegativeButton("إغلاق", null)
                    .show();
            });
        }, "تعذر تحميل سجل التغييرات");
    }

    private void listReleases() {
        if (!requireProject()) return;
        runWork(() -> {
            JSONArray releases = requestArray(repoPath() + "/releases?per_page=50");
            String[] labels = new String[releases.length()];
            for (int i = 0; i < releases.length(); i++) {
                JSONObject release = releases.optJSONObject(i);
                labels[i] = release.optString("tag_name") + " — " + release.optString("name");
            }
            handler.post(() -> {
                if (releases.length() == 0) {
                    toast("لا توجد إصدارات منشورة لهذا المشروع.");
                    return;
                }
                new AlertDialog.Builder(this)
                    .setTitle("إصدارات المشروع")
                    .setItems(labels, (dialog, which) ->
                        openUrl(releases.optJSONObject(which).optString("html_url")))
                    .setNegativeButton("إغلاق", null)
                    .show();
            });
        }, "تعذر تحميل الإصدارات");
    }


    private void chooseRepository() {
        refreshLocalState();
        if (token.isEmpty()) {
            toast("افتح الإعدادات واتصل بحساب GitHub أولاً.");
            openSettings();
            return;
        }
        runWork(() -> {
            JSONArray all = new JSONArray();
            for (int page = 1; page <= 10; page++) {
                JSONArray part = requestArray("/user/repos?visibility=all&affiliation=owner,collaborator,organization_member&per_page=100&sort=updated&page=" + page);
                for (int i = 0; i < part.length(); i++) all.put(part.get(i));
                if (part.length() < 100) break;
            }
            String[] labels = new String[all.length()];
            for (int i = 0; i < all.length(); i++) {
                JSONObject item = all.optJSONObject(i);
                labels[i] = item.optString("full_name") +
                    (item.optBoolean("private") ? "  • خاص" : "  • عام");
            }
            handler.post(() -> {
                new AlertDialog.Builder(this)
                    .setTitle("اختر مشروع GitHub")
                    .setItems(labels, (dialog, which) -> {
                        JSONObject item = all.optJSONObject(which);
                        if (item == null) return;
                        selectedRepo = item.optString("full_name");
                        vault.saveSelectedRepo(selectedRepo);
                        getSharedPreferences("project_prefs", MODE_PRIVATE)
                            .edit().remove("branch:" + selectedRepo).apply();
                        updateLocalCards();
                        setStatus("تم اختيار المشروع: " + selectedRepo);
                    })
                    .setNegativeButton("إغلاق", null)
                    .show();
            });
        }, "تعذر تحميل المستودعات");
    }

    private String branchPreferenceKey() {
        return "branch:" + selectedRepo;
    }

    private String branchForProject() throws Exception {
        String saved = getSharedPreferences("project_prefs", MODE_PRIVATE)
            .getString(branchPreferenceKey(), "");
        if (!saved.isEmpty()) return saved;
        JSONObject repo = request("GET", repoPath(), null);
        return repo.optString("default_branch", "main");
    }

    private void chooseBranch() {
        if (!requireProject()) return;
        runWork(() -> {
            JSONArray branches = requestArray(repoPath() + "/branches?per_page=100");
            if (branches.length() == 0) throw new IOException("لم أجد فروعاً في هذا المستودع.");
            String[] names = new String[branches.length()];
            for (int i = 0; i < branches.length(); i++) {
                names[i] = branches.optJSONObject(i).optString("name");
            }
            String active = branchForProject();
            handler.post(() -> {
                new AlertDialog.Builder(this)
                    .setTitle("فرع العمل الحالي: " + active)
                    .setItems(names, (dialog, which) -> {
                        String chosen = names[which];
                        getSharedPreferences("project_prefs", MODE_PRIVATE)
                            .edit().putString(branchPreferenceKey(), chosen).apply();
                        updateLocalCards();
                        setStatus("تم اختيار الفرع: " + chosen);
                    })
                    .setNegativeButton("إغلاق", null)
                    .show();
            });
        }, "تعذر تحميل الفروع");
    }

    private String encodePath(String path) throws Exception {
        StringBuilder encoded = new StringBuilder();
        String[] parts = path.split("/");
        for (String part : parts) {
            if (encoded.length() > 0) encoded.append("/");
            encoded.append(URLEncoder.encode(part, "UTF-8").replace("+", "%20"));
        }
        return encoded.toString();
    }

    private String safeProjectPath(String raw) throws IOException {
        String p = raw.replace('\\', '/').trim();
        while (p.startsWith("/")) p = p.substring(1);
        if (p.isEmpty() || p.contains("../") || p.equals("..") || p.contains("/..")) {
            throw new IOException("مسار الملف غير صالح.");
        }
        return p;
    }

    private void browseFiles(String folder) {
        if (!requireProject()) return;
        runWork(() -> {
            String branch = branchForProject();
            String pathPart = folder.isEmpty() ? "" : "/" + encodePath(folder);
            JSONArray entries = requestArray(repoPath() + "/contents" + pathPart + "?ref=" + URLEncoder.encode(branch, "UTF-8"));
            String[] labels = new String[entries.length()];
            for (int i = 0; i < entries.length(); i++) {
                JSONObject item = entries.optJSONObject(i);
                String name = item.optString("name");
                labels[i] = "dir".equals(item.optString("type")) ? "📁  " + name : "📄  " + name;
            }
            handler.post(() -> {
                AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                    .setTitle(folder.isEmpty() ? selectedRepo : folder)
                    .setItems(labels, (d, which) -> {
                        JSONObject item = entries.optJSONObject(which);
                        if (item == null) return;
                        String itemPath = item.optString("path");
                        if ("dir".equals(item.optString("type"))) browseFiles(itemPath);
                        else showFileActions(item);
                    })
                    .setPositiveButton("إنشاء ملف هنا", (d, which) -> createFileIn(folder))
                    .setNegativeButton("إغلاق", null);
                if (!folder.isEmpty()) {
                    int slash = folder.lastIndexOf("/");
                    String parent = slash < 0 ? "" : folder.substring(0, slash);
                    dialog.setNeutralButton("المجلد الأعلى", (d, which) -> browseFiles(parent));
                }
                dialog.show();
            });
        }, "تعذر استعراض ملفات المشروع");
    }

    private void showFileActions(JSONObject file) {
        String path = file.optString("path");
        new AlertDialog.Builder(this)
            .setTitle(file.optString("name"))
            .setItems(new String[]{"فتح / تعديل", "حذف الملف", "فتح في GitHub"}, (dialog, which) -> {
                if (which == 0) editTextFile(path);
                else if (which == 1) confirmDeleteFile(file);
                else openUrl(file.optString("html_url"));
            })
            .setNegativeButton("إلغاء", null)
            .show();
    }

    private boolean isLikelyTextFile(String path) {
        String p = path.toLowerCase(Locale.ROOT);
        String[] extensions = {".txt", ".md", ".markdown", ".java", ".kt", ".xml",
            ".json", ".gradle", ".yml", ".yaml", ".html", ".htm", ".css", ".js",
            ".ts", ".py", ".properties", ".sh", ".csv", ".toml", ".ini", ".sql",
            ".gitignore", ".conf", ".log"};
        if (!p.contains(".")) return true;
        for (String extension : extensions) if (p.endsWith(extension)) return true;
        return false;
    }

    private void editTextFile(String path) {
        runWork(() -> {
            String branch = branchForProject();
            JSONObject file = request("GET", repoPath() + "/contents/" + encodePath(path) +
                "?ref=" + URLEncoder.encode(branch, "UTF-8"), null);
            long size = file.optLong("size", 0);
            if (size > 500000) throw new IOException("الملف كبير جداً للتحرير داخل الهاتف (الحد 500 KB).");
            if (!isLikelyTextFile(path)) {
                handler.post(() -> new AlertDialog.Builder(this)
                    .setTitle("ملف غير نصي")
                    .setMessage("هذا الملف يبدو ثنائياً، لذلك لن أفتحه كمحرر نصوص حتى لا يتلف. يمكنك فتحه في GitHub.")
                    .setPositiveButton("فتح في GitHub", (d, w) -> openUrl(file.optString("html_url")))
                    .setNegativeButton("إغلاق", null).show());
                return;
            }
            String encoded = file.optString("content", "").replace("\\n", "");
            byte[] decoded = android.util.Base64.decode(encoded, android.util.Base64.DEFAULT);
            String text = new String(decoded, StandardCharsets.UTF_8);
            String sha = file.optString("sha");
            handler.post(() -> showTextEditor(path, text, sha, branch));
        }, "تعذر فتح الملف");
    }

    private void showTextEditor(String path, String content, String sha, String branch) {
        EditText editor = new EditText(this);
        editor.setText(content);
        editor.setTextSize(13);
        editor.setGravity(Gravity.TOP | Gravity.RIGHT);
        editor.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        editor.setMinLines(10);
        editor.setMaxLines(20);
        editor.setPadding(dp(12), dp(10), dp(12), dp(10));
        new AlertDialog.Builder(this)
            .setTitle("تحرير: " + path)
            .setView(editor)
            .setPositiveButton("حفظ التعديلات", (dialog, which) -> {
                String updated = editor.getText().toString();
                runWork(() -> {
                    JSONObject body = new JSONObject();
                    body.put("message", "Update " + path + " using Rafiki");
                    body.put("content", android.util.Base64.encodeToString(
                        updated.getBytes(StandardCharsets.UTF_8), android.util.Base64.NO_WRAP));
                    body.put("sha", sha);
                    body.put("branch", branch);
                    request("PUT", repoPath() + "/contents/" + encodePath(path), body);
                    handler.post(() -> setStatus("تم حفظ التعديلات في " + path));
                }, "تعذر حفظ الملف");
            })
            .setNegativeButton("إلغاء", null)
            .show();
    }

    private void confirmDeleteFile(JSONObject file) {
        String path = file.optString("path");
        String sha = file.optString("sha");
        new AlertDialog.Builder(this)
            .setTitle("تأكيد حذف الملف")
            .setMessage("سيتم حذف " + path + " بإنشاء commit جديد في الفرع المحدد. لا يمكن التراجع عنه من داخل التطبيق.")
            .setPositiveButton("حذف", (dialog, which) -> runWork(() -> {
                String branch = branchForProject();
                JSONObject body = new JSONObject();
                body.put("message", "Delete " + path + " using Rafiki");
                body.put("sha", sha);
                body.put("branch", branch);
                request("DELETE", repoPath() + "/contents/" + encodePath(path), body);
                handler.post(() -> setStatus("تم حذف الملف: " + path));
            }, "تعذر حذف الملف"))
            .setNegativeButton("إلغاء", null)
            .show();
    }

    private void createFile() {
        createFileIn("");
    }

    private void createFileIn(String folder) {
        if (!requireProject()) return;
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(12), dp(8), dp(12), 0);
        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setHint(folder.isEmpty() ? "مسار الملف مثلاً README.md" : "اسم الملف داخل " + folder);
        EditText content = new EditText(this);
        content.setHint("محتوى الملف");
        content.setGravity(Gravity.TOP | Gravity.RIGHT);
        content.setMinLines(6);
        content.setMaxLines(12);
        form.addView(name);
        form.addView(content);
        new AlertDialog.Builder(this)
            .setTitle("إنشاء ملف نصي")
            .setView(form)
            .setPositiveButton("إنشاء وحفظ", (dialog, which) -> {
                String fileName = name.getText().toString().trim();
                if (!folder.isEmpty() && !fileName.startsWith(folder + "/")) fileName = folder + "/" + fileName;
                final String target;
                try { target = safeProjectPath(fileName); }
                catch (Exception e) { toast(e.getMessage()); return; }
                final String data = content.getText().toString();
                runWork(() -> {
                    String branch = branchForProject();
                    JSONObject body = new JSONObject();
                    body.put("message", "Create " + target + " using Rafiki");
                    body.put("content", android.util.Base64.encodeToString(
                        data.getBytes(StandardCharsets.UTF_8), android.util.Base64.NO_WRAP));
                    body.put("branch", branch);
                    request("PUT", repoPath() + "/contents/" + encodePath(target), body);
                    handler.post(() -> setStatus("تم إنشاء الملف: " + target));
                }, "تعذر إنشاء الملف");
            })
            .setNegativeButton("إلغاء", null)
            .show();
    }

    private void dispatchWorkflow() {
        if (!requireProject()) return;
        runWork(() -> {
            JSONObject response = request("GET", repoPath() + "/actions/workflows?per_page=100", null);
            JSONArray workflows = response.optJSONArray("workflows");
            if (workflows == null || workflows.length() == 0) {
                throw new IOException("لا توجد ملفات سير عمل Actions في هذا المستودع.");
            }
            String[] labels = new String[workflows.length()];
            for (int i = 0; i < workflows.length(); i++) {
                JSONObject workflow = workflows.optJSONObject(i);
                labels[i] = workflow.optString("name") + "  (" + workflow.optString("state") + ")";
            }
            handler.post(() -> new AlertDialog.Builder(this)
                .setTitle("اختر سير العمل لتشغيله")
                .setItems(labels, (dialog, which) -> {
                    JSONObject workflow = workflows.optJSONObject(which);
                    if (workflow == null) return;
                    String id = workflow.optString("id");
                    new AlertDialog.Builder(this)
                        .setTitle("تشغيل " + workflow.optString("name"))
                        .setMessage("سيتم تشغيله على الفرع: " + getSharedPreferences("project_prefs", MODE_PRIVATE)
                            .getString(branchPreferenceKey(), "الفرع الافتراضي") + ". تأكد أن هذا السير يدعم workflow_dispatch.")
                        .setPositiveButton("تشغيل الآن", (d, w) -> runWork(() -> {
                            String branch = branchForProject();
                            JSONObject body = new JSONObject();
                            body.put("ref", branch);
                            request("POST", repoPath() + "/actions/workflows/" + id + "/dispatches", body);
                            handler.post(() -> setStatus("أرسلنا طلب تشغيل " + workflow.optString("name") +
                                " على الفرع " + branch + ". افتح حالة البناء لمتابعته."));
                        }, "تعذر تشغيل سير العمل — قد يحتاج Actions: write أو workflow_dispatch"))
                        .setNegativeButton("إلغاء", null)
                        .show();
                })
                .setNegativeButton("إغلاق", null)
                .show());
        }, "تعذر تحميل ملفات Actions");
    }

    private void downloadRepositoryArchive() {
        if (!requireProject()) return;
        runWork(() -> {
            String branch = branchForProject();
            String[] repoName = selectedRepo.split("/", 2);
            String fileName = repoName[1] + "-" + branch.replaceAll("[^A-Za-z0-9._-]", "_") + ".zip";
            String encodedBranch = URLEncoder.encode(branch, "UTF-8");
            handler.post(() -> requestDownload(
                repoPath() + "/zipball/" + encodedBranch, fileName));
        }, "تعذر تجهيز نسخة المشروع");
    }

    private void requestDownload(String apiPath, String fileName) {
        pendingDownloadApiPath = apiPath;
        pendingDownloadName = fileName;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/zip");
        intent.putExtra(Intent.EXTRA_TITLE, fileName);
        startActivityForResult(intent, REQUEST_SAVE_DOWNLOAD);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_SAVE_DOWNLOAD || resultCode != RESULT_OK ||
            data == null || data.getData() == null) return;
        Uri destination = data.getData();
        String apiPath = pendingDownloadApiPath;
        String name = pendingDownloadName;
        pendingDownloadApiPath = "";
        pendingDownloadName = "";
        runWork(() -> downloadToUri(apiPath, destination), "تعذر تنزيل " + name);
    }

    private void downloadToUri(String apiPath, Uri destination) throws Exception {
        URL url = new URL(API + apiPath);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(30000);
        connection.setReadTimeout(60000);
        connection.setRequestProperty("Authorization", "Bearer " + token);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
        int code = connection.getResponseCode();
        if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
            String location = connection.getHeaderField("Location");
            connection.disconnect();
            if (location == null || !location.startsWith("https://")) {
                throw new IOException("رابط التنزيل الذي أعاده GitHub غير صالح.");
            }
            connection = (HttpURLConnection) new URL(location).openConnection();
            connection.setConnectTimeout(30000);
            connection.setReadTimeout(120000);
            code = connection.getResponseCode();
        }
        if (code < 200 || code >= 300) {
            InputStream error = connection.getErrorStream();
            if (error != null) error.close();
            connection.disconnect();
            throw new IOException("فشل التنزيل من GitHub (HTTP " + code + ").");
        }
        long expected = connection.getContentLengthLong();
        try (InputStream in = connection.getInputStream();
             OutputStream out = getContentResolver().openOutputStream(destination, "w")) {
            if (out == null) throw new IOException("تعذر فتح مكان حفظ الملف.");
            byte[] buffer = new byte[16384];
            long total = 0;
            int count;
            while ((count = in.read(buffer)) != -1) {
                out.write(buffer, 0, count);
                total += count;
                final long done = total;
                if (total % (1024 * 1024) < buffer.length) {
                    handler.post(() -> setStatus("جارٍ التنزيل: " + (done / 1024) + " KB"));
                }
            }
            out.flush();
            final long finalTotal = total;
            handler.post(() -> setStatus("اكتمل التنزيل: " + (finalTotal / 1024) + " KB" +
                (expected > 0 ? " من " + (expected / 1024) + " KB" : "") + "."));
        } finally {
            connection.disconnect();
        }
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
            String branch = branchForProject();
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
                    requestDownload(repoPath() + "/actions/artifacts/" + item.optLong("id") + "/zip",
                        item.optString("name", "github-artifact") + ".zip");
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
                    body.put("target_commitish", branchForProject());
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
            String branch = branchForProject();
            JSONArray files = requestArray(repoPath() + "/contents?ref=" + URLEncoder.encode(branch, "UTF-8"));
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
