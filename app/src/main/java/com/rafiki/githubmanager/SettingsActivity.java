package com.rafiki.githubmanager;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.text.InputType;
import android.text.method.PasswordTransformationMethod;
import android.text.method.HideReturnsTransformationMethod;
import android.widget.Toast;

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
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import android.util.Base64;

public class SettingsActivity extends Activity {
    private static final String API = "https://api.github.com";
    private static final String REDIRECT_URI = "rafikigithubbeta://oauth";
    private static final String OAUTH_PREFS = "oauth_pending";
    private static final int BG = Color.rgb(10, 17, 25);
    private static final int PANEL = Color.rgb(19, 31, 43);
    private static final int CYAN = Color.rgb(94, 226, 235);

    private final android.os.Handler handler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final AtomicBoolean working = new AtomicBoolean(false);
    private TokenVault vault;
    private TextView accountStatus;
    private TextView pageStatus;
    private EditText clientIdInput;
    private EditText clientSecretInput;
    private EditText patInput;
    private Button connectPatButton;
    private Button oauthButton;
    private Button verifyButton;
    private String verifiedToken = "";
    private boolean showPat = false;
    private boolean showSecret = false;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        vault = new TokenVault(this);
        buildUi();
        clientIdInput.setText(vault.readClientId());
        clientSecretInput.setText(vault.readClientSecret());
        handleOAuthCallback(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleOAuthCallback(intent);
    }

    @Override protected void onResume() {
        super.onResume();
        refreshAccountStatus();
    }

    private void buildUi() {
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(18), dp(18), dp(18), dp(28));
        root.setBackgroundColor(BG);
        scroll.addView(root);
        setContentView(scroll);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(18), dp(16), dp(18), dp(16));
        header.setBackground(rounded(0xff123541, 0xff1c5661, 20));
        root.addView(header, params(-1, -2, 0, 0, 0, 0));

        TextView title = label("إعدادات رفيقي", 25, 0xffe9feff, true);
        header.addView(title);
        TextView subtitle = label("إدارة اتصال GitHub ومفتاح الدخول وأمان الحساب", 13, 0xffb9dce1, false);
        subtitle.setPadding(0, dp(5), 0, 0);
        header.addView(subtitle);

        Button back = button("رجوع إلى التطبيق", false);
        root.addView(back, params(-1, dp(48), 0, 10, 0, 0));
        back.setOnClickListener(v -> finish());

        addSection(root, "حالة الحساب");
        LinearLayout statusCard = card();
        accountStatus = label("جارٍ التحقق من حالة الاتصال…", 14, 0xffd7e8ed, true);
        statusCard.addView(accountStatus);
        TextView persistenceNote = label(
            "الحفظ التلقائي: بعد نجاح التحقق يُحفظ مفتاح GitHub مشفراً على هذا الهاتف. سيستعيده رفيقي تلقائياً عند فتح التطبيق وحتى بعد إعادة تشغيل الهاتف؛ لن تحتاج إلى لصقه في كل مرة. يلزم إدخال مفتاح جديد فقط بعد تسجيل الخروج، أو حذف بيانات التطبيق/إلغاء تثبيته، أو إلغاء المفتاح أو انتهاء صلاحيته.",
            12, 0xff9db3bd, false);
        persistenceNote.setPadding(0, dp(8), 0, dp(4));
        statusCard.addView(persistenceNote);
        verifyButton = button("اختبار الاتصال الآن", false);
        statusCard.addView(verifyButton);
        verifyButton.setOnClickListener(v -> verifyAccount(true));
        root.addView(statusCard);

        addSection(root, "مفتاح GitHub الشخصي — PAT");
        TextView patHelp = label("هذا هو الخيار الأبسط لمعظم المستخدمين. أنشئ مفتاحاً محدود الصلاحيات، والصقه هنا مرة واحدة فقط. بعد نجاح الاختبار يحفظه رفيقي تلقائياً ويستخدمه في المرات القادمة دون طلبه مجدداً.", 12, 0xff9db3bd, false);
        root.addView(patHelp);

        patInput = edit("الصق مفتاح GitHub هنا");
        patInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        patInput.setTransformationMethod(PasswordTransformationMethod.getInstance());
        patInput.setTextDirection(View.TEXT_DIRECTION_LTR);
        root.addView(patInput);

        Button showPatButton = button("إظهار / إخفاء المفتاح", false);
        root.addView(showPatButton);
        showPatButton.setOnClickListener(v -> {
            showPat = !showPat;
            patInput.setTransformationMethod(showPat ? HideReturnsTransformationMethod.getInstance()
                : PasswordTransformationMethod.getInstance());
            patInput.setSelection(patInput.getText().length());
        });

        connectPatButton = button("التحقق من المفتاح وحفظ الاتصال", true);
        root.addView(connectPatButton);
        connectPatButton.setOnClickListener(v -> connectWithPat());

        Button createPatButton = button("إنشاء مفتاح محدود من GitHub", false);
        root.addView(createPatButton);
        createPatButton.setOnClickListener(v -> openUrl(
            "https://github.com/settings/personal-access-tokens/new?name=Rafiki+GitHub+Manager&description=Scoped+token+for+the+Rafiki+Android+app&contents=write&actions=write&issues=write&pull_requests=write&pages=write&administration=write"));

        TextView permissions = label("الصلاحيات المقترحة حسب الأدوات: Contents للملفات والرفع، Actions لتشغيل ومتابعة البناء، Issues للمشكلات، Pull requests لطلبات السحب، Pages لنشر المواقع، وAdministration لإنشاء المستودعات. اختر المستودعات المطلوبة فقط ولا تمنح صلاحيات لا تحتاجها.", 12, 0xff8197a3, false);
        permissions.setPadding(0, dp(6), 0, 0);
        root.addView(permissions);

        addSection(root, "تسجيل الدخول عبر تطبيق GitHub (اختياري)");
        TextView oauthHelp = label("هذا الخيار يحتاج Client ID وClient Secret من تطبيق OAuth الذي أعددته في GitHub. لا تضع المفتاح الشخصي PAT في هذه الخانات.", 12, 0xff9db3bd, false);
        root.addView(oauthHelp);

        clientIdInput = edit("OAuth Client ID");
        clientIdInput.setTextDirection(View.TEXT_DIRECTION_LTR);
        root.addView(clientIdInput);

        clientSecretInput = edit("OAuth Client Secret");
        clientSecretInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        clientSecretInput.setTransformationMethod(PasswordTransformationMethod.getInstance());
        clientSecretInput.setTextDirection(View.TEXT_DIRECTION_LTR);
        root.addView(clientSecretInput);

        Button showSecretButton = button("إظهار / إخفاء Client Secret", false);
        root.addView(showSecretButton);
        showSecretButton.setOnClickListener(v -> {
            showSecret = !showSecret;
            clientSecretInput.setTransformationMethod(showSecret ? HideReturnsTransformationMethod.getInstance()
                : PasswordTransformationMethod.getInstance());
            clientSecretInput.setSelection(clientSecretInput.getText().length());
        });

        Button saveOAuth = button("حفظ إعدادات OAuth", false);
        root.addView(saveOAuth);
        saveOAuth.setOnClickListener(v -> saveOAuthCredentials(true));

        oauthButton = button("حفظ الإعدادات وفتح GitHub لتسجيل الدخول", false);
        root.addView(oauthButton);
        oauthButton.setOnClickListener(v -> beginOAuthLogin());

        TextView secretNote = label("ملاحظة أمان: يحفظ التطبيق Client Secret والمفاتيح محلياً بتشفير Android Keystore. ومع ذلك، يظل PAT محدود الصلاحيات والمستودعات هو الأنسب للاستخدام اليومي.", 12, 0xff8197a3, false);
        secretNote.setPadding(0, dp(8), 0, 0);
        root.addView(secretNote);

        addSection(root, "إدارة الجلسة");
        Button logout = button("تسجيل الخروج ومسح جلسة GitHub", false);
        root.addView(logout);
        logout.setOnClickListener(v -> confirmLogout());

        pageStatus = label("تظل المفاتيح محفوظة على هذا الهاتف فقط، ولا تظهر أثناء إدارة المشاريع.", 12, 0xff9db3bd, false);
        pageStatus.setPadding(dp(12), dp(12), dp(12), dp(12));
        pageStatus.setBackground(rounded(PANEL, 0xff263b4a, 16));
        root.addView(pageStatus, params(-1, -2, 0, 16, 0, 0));
    }

    private void refreshAccountStatus() {
        String saved = vault.read();
        if (saved.isEmpty()) {
            accountStatus.setText("غير متصل — أضف مفتاح PAT أو استخدم تسجيل الدخول عبر OAuth.");
            verifiedToken = "";
            return;
        }
        if (!saved.equals(verifiedToken)) verifyAccount(false);
    }

    private void verifyAccount(boolean userRequested) {
        String saved = vault.read();
        if (saved.isEmpty()) {
            accountStatus.setText("لا توجد جلسة محفوظة. أضف مفتاح GitHub أولاً.");
            setPageStatus("لم يتم العثور على مفتاح محفوظ.");
            return;
        }
        if (!working.compareAndSet(false, true)) return;
        setActionButtons(false);
        accountStatus.setText("جارٍ التحقق الفعلي من الاتصال بحساب GitHub…");
        new Thread(() -> {
            try {
                JSONObject me = apiRequest("GET", "/user", null, saved, true);
                String login = me.optString("login", "");
                if (login.isEmpty()) throw new IOException("لم يرجع GitHub اسم الحساب.");
                String active = vault.read();
                verifiedToken = active;
                handler.post(() -> {
                    accountStatus.setText("متصل فعلياً بحساب GitHub\n@" + login);
                    setPageStatus("تم قبول الجلسة من GitHub بنجاح.");
                });
            } catch (Exception e) {
                verifiedToken = "";
                String message = friendlyError(e);
                handler.post(() -> {
                    accountStatus.setText("تعذر تأكيد الاتصال بحساب GitHub.");
                    setPageStatus(message);
                    if (userRequested) toast(message);
                });
            } finally {
                working.set(false);
                handler.post(() -> setActionButtons(true));
            }
        }).start();
    }

    private void connectWithPat() {
        String candidate = patInput.getText().toString().trim();
        if (candidate.isEmpty()) {
            toast("الصق مفتاح PAT أولاً.");
            patInput.requestFocus();
            return;
        }
        if (!working.compareAndSet(false, true)) return;
        setActionButtons(false);
        setPageStatus("جارٍ اختبار المفتاح مع GitHub قبل حفظه…");
        new Thread(() -> {
            try {
                JSONObject me = apiRequest("GET", "/user", null, candidate, false);
                String login = me.optString("login", "");
                if (login.isEmpty()) throw new IOException("لم يرجع GitHub اسم الحساب.");
                vault.save(candidate);
                vault.clearRefreshToken();
                verifiedToken = candidate;
                handler.post(() -> {
                    accountStatus.setText("متصل فعلياً بحساب GitHub\n@" + login);
                    patInput.setText("");
                    setPageStatus("تم التحقق من المفتاح وحفظه مشفراً على الهاتف.");
                    toast("تم الاتصال وحفظ المفتاح بأمان.");
                });
            } catch (Exception e) {
                String message = friendlyError(e);
                handler.post(() -> {
                    setPageStatus("لم يتم حفظ المفتاح لأن التحقق فشل.\n" + message);
                    toast(message);
                });
            } finally {
                working.set(false);
                handler.post(() -> setActionButtons(true));
            }
        }).start();
    }

    private boolean saveOAuthCredentials(boolean showMessage) {
        String clientId = clientIdInput.getText().toString().trim();
        String clientSecret = clientSecretInput.getText().toString().trim();
        if (clientId.isEmpty() || clientSecret.isEmpty()) {
            toast("أدخل Client ID وClient Secret معاً.");
            return false;
        }
        try {
            vault.saveClientId(clientId);
            vault.saveClientSecret(clientSecret);
            if (showMessage) setPageStatus("تم حفظ إعدادات OAuth. Client Secret محفوظ بتشفير Android Keystore.");
            return true;
        } catch (Exception e) {
            setPageStatus("تعذر حفظ إعدادات OAuth: " + e.getMessage());
            return false;
        }
    }

    private void beginOAuthLogin() {
        String clientId = clientIdInput.getText().toString().trim();
        String clientSecret = clientSecretInput.getText().toString().trim();
        if (clientId.isEmpty() || clientSecret.isEmpty()) {
            toast("أدخل Client ID وClient Secret أولاً.");
            return;
        }
        if (!saveOAuthCredentials(false)) return;
        try {
            byte[] random = new byte[32];
            new SecureRandom().nextBytes(random);
            String verifier = Base64.encodeToString(random, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
            String challenge = Base64.encodeToString(MessageDigest.getInstance("SHA-256")
                .digest(verifier.getBytes(StandardCharsets.US_ASCII)),
                Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
            byte[] stateBytes = new byte[24];
            new SecureRandom().nextBytes(stateBytes);
            String state = Base64.encodeToString(stateBytes, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
            getSharedPreferences(OAUTH_PREFS, MODE_PRIVATE).edit()
                .putString("verifier", verifier).putString("state", state).apply();

            Uri auth = Uri.parse("https://github.com/login/oauth/authorize").buildUpon()
                .appendQueryParameter("client_id", clientId)
                .appendQueryParameter("redirect_uri", REDIRECT_URI)
                .appendQueryParameter("scope", "repo")
                .appendQueryParameter("state", state)
                .appendQueryParameter("code_challenge", challenge)
                .appendQueryParameter("code_challenge_method", "S256")
                .build();
            setPageStatus("افتح GitHub ووافق على التفويض، ثم سيعود التطبيق إلى هذه الصفحة.");
            startActivity(new Intent(Intent.ACTION_VIEW, auth));
        } catch (Exception e) {
            setPageStatus("تعذر بدء تسجيل الدخول: " + e.getMessage());
        }
    }

    private void handleOAuthCallback(Intent intent) {
        Uri uri = intent == null ? null : intent.getData();
        if (uri == null || !"rafikigithubbeta".equals(uri.getScheme()) || !"oauth".equals(uri.getHost())) return;

        String error = uri.getQueryParameter("error");
        if (error != null) {
            setPageStatus("لم يكتمل التفويض: " + error);
            return;
        }

        String code = uri.getQueryParameter("code");
        String state = uri.getQueryParameter("state");
        android.content.SharedPreferences pending = getSharedPreferences(OAUTH_PREFS, MODE_PRIVATE);
        String expected = pending.getString("state", "");
        String verifier = pending.getString("verifier", "");
        if (code == null || state == null || !state.equals(expected) || verifier.isEmpty()) {
            setPageStatus("تعذر التحقق من رجوع GitHub. أعد المحاولة من الإعدادات.");
            return;
        }
        pending.edit().clear().apply();

        String clientId = vault.readClientId();
        String clientSecret = vault.readClientSecret();
        if (clientId.isEmpty() || clientSecret.isEmpty()) {
            setPageStatus("إعدادات OAuth غير مكتملة. احفظ Client ID وClient Secret ثم أعد المحاولة.");
            return;
        }
        setPageStatus("تمت الموافقة. جارٍ إكمال الاتصال والتحقق من الحساب…");
        if (!working.compareAndSet(false, true)) return;
        setActionButtons(false);
        new Thread(() -> {
            try {
                Map<String, String> params = new HashMap<>();
                params.put("client_id", clientId);
                params.put("client_secret", clientSecret);
                params.put("code", code);
                params.put("redirect_uri", REDIRECT_URI);
                params.put("code_verifier", verifier);
                JSONObject answer = formPost("https://github.com/login/oauth/access_token", params);
                String access = answer.optString("access_token", "");
                if (access.isEmpty()) throw new IOException(answer.optString("error_description",
                    answer.optString("error", "لم يرجع GitHub مفتاح الدخول.")));
                vault.save(access);
                String refresh = answer.optString("refresh_token", "");
                if (!refresh.isEmpty()) vault.saveRefreshToken(refresh);
                else vault.clearRefreshToken();
                long expires = answer.optLong("expires_in", 0);
                vault.saveExpiresAt(expires > 0 ? System.currentTimeMillis() + expires * 1000L : 0L);

                JSONObject me = apiRequest("GET", "/user", null, access, false);
                String login = me.optString("login", "");
                if (login.isEmpty()) throw new IOException("تم التفويض لكن GitHub لم يرجع اسم الحساب.");
                verifiedToken = access;
                handler.post(() -> {
                    accountStatus.setText("متصل فعلياً بحساب GitHub\n@" + login);
                    setPageStatus("اكتمل تسجيل الدخول عبر OAuth وتم حفظ الجلسة مشفرة.");
                    toast("تم تسجيل الدخول بنجاح.");
                });
            } catch (Exception e) {
                verifiedToken = "";
                String message = friendlyError(e);
                handler.post(() -> {
                    setPageStatus("فشل إكمال تسجيل الدخول: " + message);
                    toast(message);
                });
            } finally {
                working.set(false);
                handler.post(() -> setActionButtons(true));
            }
        }).start();
    }

    private JSONObject apiRequest(String method, String path, JSONObject body, String auth,
                                  boolean mayRefresh) throws Exception {
        URL url = new URL(path.startsWith("https://") ? path : API + path);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        try {
            connection.setRequestMethod(method);
            connection.setConnectTimeout(25000);
            connection.setReadTimeout(35000);
            connection.setRequestProperty("User-Agent", "Rafiki-GitHub-Android/1.5");
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
            if (auth != null && !auth.isEmpty())
                connection.setRequestProperty("Authorization", "Bearer " + auth);
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
            }
            int code = connection.getResponseCode();
            InputStream stream = code >= 200 && code < 300
                ? connection.getInputStream() : connection.getErrorStream();
            StringBuilder response = new StringBuilder();
            if (stream != null) {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) response.append(line);
                }
            }
            JSONObject json;
            try { json = response.length() == 0 ? new JSONObject() : new JSONObject(response.toString()); }
            catch (Exception ignored) { json = new JSONObject(); }

            if (code == 401 && mayRefresh && auth != null && auth.equals(vault.read()) &&
                !vault.readRefreshToken().isEmpty()) {
                refreshOAuthToken();
                return apiRequest(method, path, body, vault.read(), false);
            }
            if (code < 200 || code >= 300)
                throw new IOException(json.optString("message", "GitHub HTTP " + code) + " (HTTP " + code + ")");
            return json;
        } finally {
            connection.disconnect();
        }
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
        String nextRefresh = result.optString("refresh_token", refresh);
        if (!nextRefresh.isEmpty()) vault.saveRefreshToken(nextRefresh);
        long seconds = result.optLong("expires_in", 0);
        vault.saveExpiresAt(seconds > 0 ? System.currentTimeMillis() + seconds * 1000L : 0L);
    }

    private JSONObject formPost(String urlText, Map<String, String> params) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(urlText).openConnection();
        try {
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(25000);
            connection.setRequestProperty("User-Agent", "Rafiki-GitHub-Android/1.5");
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=utf-8");
            StringBuilder encoded = new StringBuilder();
            for (Map.Entry<String, String> entry : params.entrySet()) {
                if (encoded.length() > 0) encoded.append("&");
                encoded.append(URLEncoder.encode(entry.getKey(), "UTF-8"))
                    .append("=")
                    .append(URLEncoder.encode(entry.getValue(), "UTF-8"));
            }
            try (OutputStream out = connection.getOutputStream()) {
                out.write(encoded.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = connection.getResponseCode();
            InputStream stream = code >= 200 && code < 300
                ? connection.getInputStream() : connection.getErrorStream();
            StringBuilder response = new StringBuilder();
            if (stream != null) {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) response.append(line);
                }
            }
            JSONObject json = response.length() == 0 ? new JSONObject() : new JSONObject(response.toString());
            if (code < 200 || code >= 300)
                throw new IOException(json.optString("error_description", json.optString("error", "OAuth HTTP " + code)));
            return json;
        } finally {
            connection.disconnect();
        }
    }

    private void setActionButtons(boolean enabled) {
        if (connectPatButton != null) connectPatButton.setEnabled(enabled);
        if (oauthButton != null) oauthButton.setEnabled(enabled);
        if (verifyButton != null) verifyButton.setEnabled(enabled);
    }

    private void setPageStatus(String message) {
        if (pageStatus != null) pageStatus.setText(message);
    }

    private String friendlyError(Exception error) {
        String detail = error.getMessage() == null ? "" : error.getMessage();
        String lower = detail.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("http 401") || lower.contains("bad credentials"))
            return "المفتاح غير صحيح أو انتهت صلاحيته. أنشئ مفتاحاً جديداً.";
        if (lower.contains("http 403") && lower.contains("rate limit"))
            return "وصلت إلى حد طلبات GitHub المؤقت. حاول لاحقاً.";
        if (lower.contains("http 403"))
            return "المفتاح لا يملك الصلاحية المطلوبة. راجع صلاحياته والمستودعات المحددة.";
        if (lower.contains("http 404"))
            return "لم يعثر GitHub على العنصر أو لا يملك المفتاح صلاحية رؤيته.";
        return detail.isEmpty() ? "حدث خطأ غير معروف." : detail;
    }

    private void confirmLogout() {
        new AlertDialog.Builder(this)
            .setTitle("تسجيل الخروج")
            .setMessage("سيتم حذف جلسة GitHub المحفوظة والمستودع المحدد من هذا الهاتف. ستظل إعدادات OAuth محفوظة.")
            .setPositiveButton("تسجيل الخروج", (d, w) -> {
                vault.clear();
                verifiedToken = "";
                accountStatus.setText("تم تسجيل الخروج — لا توجد جلسة محفوظة.");
                setPageStatus("أزيلت جلسة GitHub من هذا الهاتف.");
                toast("تم تسجيل الخروج.");
            })
            .setNegativeButton("إلغاء", null)
            .show();
    }

    private void openUrl(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (Exception e) { toast("تعذر فتح صفحة GitHub."); }
    }

    private LinearLayout card() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(12), dp(14), dp(12));
        box.setBackground(rounded(PANEL, 0xff263b4a, 18));
        return box;
    }

    private void addSection(LinearLayout root, String title) {
        TextView t = label(title, 17, CYAN, true);
        t.setPadding(0, dp(20), 0, dp(8));
        root.addView(t);
    }

    private EditText edit(String hint) {
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setTextSize(14);
        e.setHint(hint);
        e.setHintTextColor(0xff78909c);
        e.setTextColor(Color.WHITE);
        e.setPadding(dp(12), dp(8), dp(12), dp(8));
        e.setBackground(rounded(0xff14232d, 0xff47717e, 12));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(52));
        p.setMargins(0, dp(6), 0, dp(6));
        e.setLayoutParams(p);
        return e;
    }

    private Button button(String text, boolean primary) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(13);
        b.setAllCaps(false);
        b.setTextColor(primary ? 0xffdffeff : Color.WHITE);
        b.setBackground(rounded(primary ? 0xff16414b : PANEL, primary ? 0xff3b8a95 : 0xff294b59, 14));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(48));
        p.setMargins(0, dp(5), 0, dp(5));
        b.setLayoutParams(p);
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

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
}
