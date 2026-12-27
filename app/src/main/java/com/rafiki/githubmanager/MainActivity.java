package com.rafiki.githubmanager;

import android.app.*;
import android.os.*;
import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import java.security.MessageDigest;
import java.security.SecureRandom;
import android.util.Base64;

public class MainActivity extends Activity {
    private static final int PICK_FILES = 41;
    private static final String API = "https://api.github.com";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TokenVault vault;
    private volatile String token = "", selectedRepo = "";
    private TextView status, repoLabel, loginLabel;
    private EditText clientIdInput, clientSecretInput, patInput;
    private Button uploadButton;
    private boolean uploadViaPullRequest = true;
    private JSONArray repos = new JSONArray();
    private LinearLayout repoList;
    private static final String REDIRECT_URI = "rafikigithub://oauth";

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        vault = new TokenVault(this);
        token = vault.read();
        selectedRepo = vault.readSelectedRepo();
        buildUi();
        clientIdInput.setText(vault.readClientId());
        clientSecretInput.setText(vault.readClientSecret());
        if (!selectedRepo.isEmpty()) repoLabel.setText("المستودع المحفوظ: " + selectedRepo);
        handleOAuthCallback(getIntent());
        if (!token.isEmpty()) {
            loginLabel.setText("تم العثور على جلسة محفوظة مشفرة. جارٍ التحقق...");
            runTask(() -> {
                JSONObject me = request("GET", "/user", null, token);
                String login = me.optString("login", "");
                if (login.isEmpty()) throw new IOException("لم يرجع GitHub اسم الحساب.");
                handler.post(() -> { loginLabel.setText("متصل فعلياً: @" + login); say("نجح التحقق المباشر من جلسة GitHub المحفوظة."); loadRepos(); });
            }, "فشل التحقق من الجلسة المحفوظة");
        }
    }

    private void buildUi() {
        getWindow().setStatusBarColor(Color.rgb(12,18,24));
        getWindow().setNavigationBarColor(Color.rgb(12,18,24));
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(18), dp(20), dp(18), dp(28));
        root.setBackgroundColor(Color.rgb(12,18,24));
        scroll.addView(root);
        setContentView(scroll);

        TextView title = text("رفيقي GitHub", 25, Color.rgb(102,240,255), true);
        title.setGravity(Gravity.CENTER);
        root.addView(title);
        TextView subtitle = text("تطبيق Android لإدارة المستودعات ورفع ملفات ZIP", 14, 0xffa9bdc8, false);
        subtitle.setGravity(Gravity.CENTER);
        root.addView(subtitle);

        addSection(root, "١) تسجيل الدخول إلى GitHub");
        loginLabel = text(token.isEmpty() ? "غير متصل" : "جلسة محفوظة", 14, 0xffa9bdc8, false);
        root.addView(loginLabel);
        clientIdInput = edit("معرّف تطبيق GitHub (إعداد لمرة واحدة)");
        root.addView(clientIdInput);
        clientSecretInput = edit("Client Secret — إعداد لمرة واحدة");
        clientSecretInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        root.addView(clientSecretInput);
        Button oauth = button("تسجيل الدخول عبر موقع GitHub", true);
        root.addView(oauth);
        oauth.setOnClickListener(v -> startBrowserLogin());
        TextView oauthHelp = text("ستفتح صفحة GitHub الرسمية للموافقة، ثم يعود التطبيق تلقائياً. هذا تفويض مجاني وليس اشتراكاً.", 12, 0xff91aab5, false);
        oauthHelp.setPadding(dp(2), dp(2), dp(2), dp(8));
        root.addView(oauthHelp);

        patInput = edit("مفتاح GitHub الشخصي Fine-grained PAT");
        patInput.setInputType( android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        root.addView(patInput);
        TextView patHelp = text("لأمان أفضل اختر Fine-grained token ثم Only select repositories، وحدد المشاريع التي تريدها فقط. الصلاحيات المقترحة: Contents وActions وIssues وPull requests، وأضف Pages وAdministration عند نشر موقع.", 12, 0xff91aab5, false);
        patHelp.setPadding(dp(2), dp(2), dp(2), dp(8));
        root.addView(patHelp);
        Button createPat = button("إنشاء مفتاح محدود من موقع GitHub", false);
        root.addView(createPat);
        createPat.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(
                    "https://github.com/settings/personal-access-tokens/new?name=Rafiki+GitHub+Manager&description=Scoped+token+for+the+Rafiki+Android+app&contents=write&actions=write&issues=write&pull_requests=write&pages=write&administration=write")));
            } catch (Exception e) {
                say("تعذر فتح صفحة إنشاء المفتاح.");
            }
        });
        Button pat = button("الاتصال بالمفتاح الشخصي", false);
        root.addView(pat);
        pat.setOnClickListener(v -> connectWithPat());
        Button logout = button("تسجيل الخروج ومسح الجلسة", false);
        root.addView(logout);
        logout.setOnClickListener(v -> { token=""; selectedRepo=""; vault.clear(); repoLabel.setText("لم يتم اختيار مستودع"); loginLabel.setText("تم تسجيل الخروج"); say("تم مسح جلسة الحساب. بقي إعداد OAuth محفوظاً."); });

        addSection(root, "٢) إنشاء مستودع جديد");
        TextView createHelp = text("أنشئ مستودعاً عاماً أو خاصاً، وحدد الوصف والرابط والفرع وملفات README و.gitignore والترخيص والميزات.", 12, 0xff91aab5, false);
        root.addView(createHelp);
        Button create = button("إعداد المستودع وإنشاؤه", true);
        root.addView(create);
        create.setOnClickListener(v -> showCreateRepoDialog());

        addSection(root, "٣) المستودعات والرفع");
        repoLabel = text("لم يتم اختيار مستودع", 14, 0xffa9bdc8, false);
        root.addView(repoLabel);
        Button refresh = button("تحديث مستودعاتي", false); root.addView(refresh);
        refresh.setOnClickListener(v -> loadRepos());
        repoList = new LinearLayout(this); repoList.setOrientation(LinearLayout.VERTICAL); root.addView(repoList);
        Button choose = button("اختيار مستودع من القائمة", false); root.addView(choose);
        choose.setOnClickListener(v -> chooseRepo());
        Button openRepo = button("فتح المستودع المحدد في GitHub", false); root.addView(openRepo);
        openRepo.setOnClickListener(v -> openSelectedRepo());
        Button copyRepo = button("نسخ رابط المستودع المحدد", false); root.addView(copyRepo);
        copyRepo.setOnClickListener(v -> copySelectedRepo());
        uploadButton = button("اختيار ZIP أو ملفات متعددة", true); root.addView(uploadButton);
        uploadButton.setOnClickListener(v -> {
            if (token.isEmpty()) { say("سجل الدخول أولاً."); return; }
            if (selectedRepo.isEmpty()) { say("اختر المستودع الهدف أولاً."); return; }
            final int[] selectedMode = {0};
            String[] modes = {
                "الطريقة الآمنة: فرع جديد + طلب مراجعة (موصى بها)",
                "رفع مباشر إلى فرع العمل الحالي"
            };
            new AlertDialog.Builder(this)
                .setTitle("كيف تريد رفع الملفات؟")
                .setSingleChoiceItems(modes, 0, (dialog, which) -> selectedMode[0] = which)
                .setMessage("الطريقة الآمنة ترفع التعديلات إلى فرع منفصل وتفتح Pull Request لمراجعتها قبل دمجها.")
                .setPositiveButton("متابعة اختيار الملفات", (dialog, which) -> {
                    uploadViaPullRequest = selectedMode[0] == 0;
                    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    i.setType("*/*");
                    i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    startActivityForResult(i, PICK_FILES);
                })
                .setNegativeButton("إلغاء", null)
                .show();
        });

        addSection(root, "الحالة");
        status = text("جاهز. سجّل الدخول للبدء.", 14, 0xffa9bdc8, false);
        status.setPadding(dp(12),dp(12),dp(12),dp(12));
        status.setBackgroundColor(0xff14232d);
        root.addView(status);
        TextView note = text("الأمان: جلسة OAuth أو المفتاح تُحفظ مشفرة باستخدام Android Keystore. لا تشارك صلاحية حسابك أو مفتاحك. يتطلب التطبيق Android 9 أو أحدث واتصال إنترنت.", 12, 0xff829aa6, false);
        note.setPadding(0,dp(18),0,0); root.addView(note);
    }

    private void addSection(LinearLayout root, String s) {
        TextView t = text(s, 18, 0xff66f0ff, true);
        t.setPadding(0, dp(22), 0, dp(8)); root.addView(t);
    }
    private TextView text(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        t.setGravity(Gravity.RIGHT); t.setTextDirection(View.TEXT_DIRECTION_RTL);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setPadding(0,dp(5),0,dp(5)); return t;
    }
    private EditText edit(String hint) {
        EditText e = new EditText(this); e.setSingleLine(true); e.setTextSize(14);
        e.setHint(hint); e.setHintTextColor(0xff78909c); e.setTextColor(Color.WHITE);
        e.setPadding(dp(12),dp(8),dp(12),dp(8));
        e.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff47717e));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(52)); p.setMargins(0,dp(7),0,dp(7)); e.setLayoutParams(p);
        return e;
    }
    private Button button(String s, boolean primary) {
        Button b = new Button(this); b.setText(s); b.setTextSize(14); b.setAllCaps(false);
        b.setTextColor(primary?0xffc9fbff:0xffe8f5f8);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(primary?0xff16414b:0xff20313b));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1,dp(52)); p.setMargins(0,dp(5),0,dp(5)); b.setLayoutParams(p);
        return b;
    }
    private int dp(int n) { return (int)(n*getResources().getDisplayMetrics().density+0.5f); }
    private void say(String s) { status.setText(s); }
    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }
    private interface BackgroundTask { void run() throws Exception; }
    private void runTask(BackgroundTask work, String prefix) {
        new Thread(() -> {
            try {
                work.run();
            } catch(Exception e) {
                handler.post(() -> {
                    say(prefix + ": " + e.getMessage());
                    if (prefix.contains("التحقق من الجلسة") ||
                        prefix.contains("إكمال الاتصال") ||
                        prefix.contains("الاتصال بالمفتاح")) {
                        if (loginLabel != null) loginLabel.setText("فشل الاتصال الفعلي: " + e.getMessage());
                    }
                });
            }
        }).start();
    }

    private JSONObject request(String method,String path,JSONObject body,String auth) throws Exception {
        return request(method,path,body,auth,true);
    }
    private JSONObject request(String method,String path,JSONObject body,String auth,boolean mayRefresh) throws Exception {
        URL url=new URL(path.startsWith("https://")?path:API+path);
        HttpURLConnection c=(HttpURLConnection)url.openConnection();
        c.setRequestMethod(method);c.setConnectTimeout(30000);c.setReadTimeout(45000);
        c.setRequestProperty("User-Agent","Rafiki-GitHub-Android/1.1");
        c.setRequestProperty("Accept","application/vnd.github+json");
        c.setRequestProperty("X-GitHub-Api-Version","2022-11-28");
        if(auth!=null&&!auth.isEmpty())c.setRequestProperty("Authorization","Bearer "+auth);
        if(body!=null){c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json; charset=utf-8");try(OutputStream o=c.getOutputStream()){o.write(body.toString().getBytes(StandardCharsets.UTF_8));}}
        int code=c.getResponseCode();InputStream in=(code>=200&&code<300)?c.getInputStream():c.getErrorStream();
        StringBuilder sb=new StringBuilder();if(in!=null){BufferedReader r=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8));String line;while((line=r.readLine())!=null)sb.append(line);r.close();}c.disconnect();
        JSONObject result;try{result=new JSONObject(sb.toString());}catch(Exception ex){result=new JSONObject();}
        if(code==401&&mayRefresh&&auth!=null&&auth.equals(token)&&!vault.readRefreshToken().isEmpty()){refreshOAuthToken();return request(method,path,body,token,false);}
        if(code<200||code>=300)throw new IOException(result.optString("message","HTTP "+code)+" (HTTP "+code+")");
        return result;
    }

    private synchronized void refreshOAuthToken() throws Exception {
        String refresh=vault.readRefreshToken();if(refresh.isEmpty())throw new IOException("انتهت جلسة GitHub. سجّل الدخول مجدداً.");
        Map<String,String> p=new HashMap<>();p.put("client_id",vault.readClientId());p.put("client_secret",vault.readClientSecret());
        p.put("grant_type","refresh_token");p.put("refresh_token",refresh);
        JSONObject result=formPost("https://github.com/login/oauth/access_token",p);
        String access=result.optString("access_token","");if(access.isEmpty())throw new IOException(result.optString("error_description","تعذر تجديد جلسة GitHub"));
        vault.save(access);token=access;
        String next=result.optString("refresh_token",refresh);if(!next.isEmpty())vault.saveRefreshToken(next);
        long seconds=result.optLong("expires_in",0);vault.saveExpiresAt(seconds>0?System.currentTimeMillis()+seconds*1000L:0L);
    }
    private JSONObject formPost(String urlText, Map<String,String> params) throws Exception {
        URL url=new URL(urlText); HttpURLConnection c=(HttpURLConnection)url.openConnection();
        c.setRequestMethod("POST"); c.setDoOutput(true); c.setConnectTimeout(20000); c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent","Rafiki-GitHub-Android/1.1");
        c.setRequestProperty("Accept","application/json"); c.setRequestProperty("Content-Type","application/x-www-form-urlencoded; charset=utf-8");
        StringBuilder data=new StringBuilder();
        for(String k:params.keySet()){if(data.length()>0)data.append("&");data.append(URLEncoder.encode(k,"UTF-8")).append("=").append(URLEncoder.encode(params.get(k),"UTF-8"));}
        try(OutputStream o=c.getOutputStream()){o.write(data.toString().getBytes(StandardCharsets.UTF_8));}
        int code=c.getResponseCode(); InputStream in=(code>=200&&code<300)?c.getInputStream():c.getErrorStream();
        StringBuilder sb=new StringBuilder();if(in!=null){BufferedReader r=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8));String l;while((l=r.readLine())!=null)sb.append(l);r.close();}
        c.disconnect(); JSONObject j=new JSONObject(sb.toString());
        if(code<200||code>=300)throw new IOException(j.optString("error_description","OAuth HTTP "+code));
        return j;
    }

    private void startBrowserLogin() {
        String client=clientIdInput.getText().toString().trim();
        String clientSecret=clientSecretInput.getText().toString().trim();
        if(client.isEmpty()||clientSecret.isEmpty()){say("أدخل Client ID وClient Secret مرة واحدة من إعداد تطبيق GitHub.");return;}
        vault.saveClientId(client);
        try{vault.saveClientSecret(clientSecret);}catch(Exception e){say("تعذر حفظ إعداد OAuth المشفر: "+e.getMessage());return;}
        try {
            byte[] random=new byte[32]; new SecureRandom().nextBytes(random);
            String verifier=Base64.encodeToString(random,Base64.URL_SAFE|Base64.NO_PADDING|Base64.NO_WRAP);
            String challenge=Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)),Base64.URL_SAFE|Base64.NO_PADDING|Base64.NO_WRAP);
            byte[] stateBytes=new byte[24];new SecureRandom().nextBytes(stateBytes);
            String state=Base64.encodeToString(stateBytes,Base64.URL_SAFE|Base64.NO_PADDING|Base64.NO_WRAP);
            getSharedPreferences("oauth_pending",MODE_PRIVATE).edit().putString("verifier",verifier).putString("state",state).apply();
            Uri auth=Uri.parse("https://github.com/login/oauth/authorize").buildUpon()
                .appendQueryParameter("client_id",client).appendQueryParameter("redirect_uri",REDIRECT_URI)
                .appendQueryParameter("scope","repo").appendQueryParameter("state",state)
                .appendQueryParameter("code_challenge",challenge).appendQueryParameter("code_challenge_method","S256").build();
            say("سيتم فتح GitHub الرسمي. وافق على صلاحيات التطبيق للمتابعة.");
            startActivity(new Intent(Intent.ACTION_VIEW,auth));
        } catch(Exception e){say("تعذر بدء تسجيل الدخول: "+e.getMessage());}
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent); setIntent(intent); handleOAuthCallback(intent);
    }

    private void handleOAuthCallback(Intent intent) {
        Uri uri=intent==null?null:intent.getData();
        if(uri==null||!"rafikigithub".equals(uri.getScheme())||!"oauth".equals(uri.getHost()))return;
        String err=uri.getQueryParameter("error");
        if(err!=null){say("لم تتم الموافقة: "+err);return;}
        String code=uri.getQueryParameter("code"), state=uri.getQueryParameter("state");
        android.content.SharedPreferences pending=getSharedPreferences("oauth_pending",MODE_PRIVATE);
        String expected=pending.getString("state",""), verifier=pending.getString("verifier","");
        if(code==null||state==null||!state.equals(expected)||verifier.isEmpty()){say("تعذر التحقق من رجوع GitHub. أعد المحاولة.");return;}
        pending.edit().clear().apply();
        String client=clientIdInput.getText().toString().trim();
        if(client.isEmpty())client=vault.readClientId();
        final String clientId=client, clientSecret=vault.readClientSecret(), codeVerifier=verifier;
        say("تمت الموافقة. جارٍ إكمال الاتصال بحسابك...");
        runTask(()->{
            Map<String,String> p=new HashMap<>();p.put("client_id",clientId);p.put("code",code);
            p.put("redirect_uri",REDIRECT_URI);p.put("code_verifier",codeVerifier);p.put("client_secret",clientSecret);
            JSONObject answer=formPost("https://github.com/login/oauth/access_token",p);
            String access=answer.optString("access_token","");
            if(access.isEmpty())throw new IOException(answer.optString("error_description",answer.optString("error","لم يرجع GitHub مفتاح الدخول")));
            vault.save(access);token=access;
            String refresh=answer.optString("refresh_token","");
            if(!refresh.isEmpty())vault.saveRefreshToken(refresh);else vault.clearRefreshToken();
            long expires=answer.optLong("expires_in",0);vault.saveExpiresAt(expires>0?System.currentTimeMillis()+expires*1000L:0L);
            JSONObject me=request("GET","/user",null,access);
            handler.post(()->{loginLabel.setText("متصل فعلياً: @"+me.optString("login"));patInput.setText("");say("نجح اختبار GitHub بعد التفويض، وتم حفظ الحساب بأمان.");loadRepos();});
        },"فشل إكمال الاتصال بعد موافقة GitHub");
    }

    private void connectWithPat() {
        String t=patInput.getText().toString().trim();if(t.isEmpty()){say("أدخل المفتاح.");return;}
        say("جارٍ التحقق من المفتاح...");
        runTask(() -> {JSONObject me=request("GET","/user",null,t);vault.save(t);vault.clearRefreshToken();token=t;handler.post(()->{loginLabel.setText("متصل فعلياً: @"+me.optString("login"));patInput.setText("");say("نجح اختبار GitHub بالمفتاح، وتم حفظه مشفراً.");loadRepos();});},"فشل الاتصال بالمفتاح");
    }
    private void showCreateRepoDialog() {
        if (token.isEmpty()) {
            say("اتصل بحساب GitHub أولاً قبل إنشاء مستودع.");
            return;
        }

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(14), dp(8), dp(14), dp(12));

        TextView intro = text("املأ الاسم والإعدادات. الخيارات مكتوبة بالعربية، وسيتم إرسال قيم GitHub الصحيحة تلقائياً.", 12, 0xff91aab5, false);
        form.addView(intro);

        EditText name = edit("اسم المستودع — أحرف إنجليزية وأرقام وشرطة");
        name.setTextDirection(View.TEXT_DIRECTION_LTR);
        form.addView(name);

        EditText description = edit("وصف مختصر للمستودع (اختياري)");
        form.addView(description);

        EditText homepage = edit("رابط المشروع أو الموقع (اختياري)");
        homepage.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        homepage.setTextDirection(View.TEXT_DIRECTION_LTR);
        form.addView(homepage);

        EditText branch = edit("اسم الفرع الافتراضي");
        branch.setText("main");
        branch.setTextDirection(View.TEXT_DIRECTION_LTR);
        form.addView(branch);

        TextView visibilityLabel = text("من يمكنه رؤية المستودع؟", 13, 0xffdcebf0, false);
        visibilityLabel.setPadding(0, dp(8), 0, 0);
        form.addView(visibilityLabel);
        RadioGroup visibility = new RadioGroup(this);
        visibility.setOrientation(RadioGroup.HORIZONTAL);
        visibility.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        RadioButton publicRepo = new RadioButton(this);
        publicRepo.setText("عام — يمكن للجميع رؤيته");
        publicRepo.setTextColor(0xffdcebf0);
        publicRepo.setChecked(true);
        RadioButton privateRepo = new RadioButton(this);
        privateRepo.setText("خاص — لك ولمن تسمح له فقط");
        privateRepo.setTextColor(0xffdcebf0);
        visibility.addView(publicRepo);
        visibility.addView(privateRepo);
        form.addView(visibility);

        CheckBox initialize = dialogCheck("إنشاء README تلقائياً لبدء المستودع");
        initialize.setChecked(true);
        form.addView(initialize);

        TextView filesLabel = text("ملفات البداية", 15, 0xff66f0ff, true);
        filesLabel.setPadding(0, dp(10), 0, dp(2));
        form.addView(filesLabel);

        TextView gitignoreLabel = text("قالب تجاهل الملفات (.gitignore)", 13, 0xffdcebf0, false);
        form.addView(gitignoreLabel);
        Spinner gitignore = formSpinner(new String[]{
            "بدون قالب", "Android", "Java", "Python", "Node.js", "Gradle", "Unity", "Visual Studio Code"
        });
        form.addView(gitignore);

        TextView licenseLabel = text("رخصة المشروع", 13, 0xffdcebf0, false);
        licenseLabel.setPadding(0, dp(8), 0, 0);
        form.addView(licenseLabel);
        Spinner license = formSpinner(new String[]{
            "بدون رخصة", "MIT — مرنة وشائعة", "Apache 2.0", "GNU GPL 3.0", "BSD 3-Clause", "Unlicense"
        });
        form.addView(license);

        TextView featureLabel = text("ميزات المستودع", 15, 0xff66f0ff, true);
        featureLabel.setPadding(0, dp(10), 0, dp(2));
        form.addView(featureLabel);

        CheckBox issues = dialogCheck("تفعيل المشكلات (Issues)");
        issues.setChecked(true);
        form.addView(issues);

        CheckBox projects = dialogCheck("تفعيل لوحات المشاريع (Projects)");
        projects.setChecked(false);
        form.addView(projects);

        CheckBox wiki = dialogCheck("تفعيل الويكي (Wiki)");
        wiki.setChecked(false);
        form.addView(wiki);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(form);

        AlertDialog dialog = new AlertDialog.Builder(this)
            .setTitle("إعداد مستودع GitHub")
            .setView(scroll)
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("إنشاء المستودع", null)
            .create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String repoName = name.getText().toString().trim();
            String repoDescription = description.getText().toString().trim();
            String repoHomepage = homepage.getText().toString().trim();
            String defaultBranch = branch.getText().toString().trim();
            String gitignoreTemplate = gitignoreTemplate(gitignore.getSelectedItemPosition());
            String licenseTemplate = licenseTemplate(license.getSelectedItemPosition());

            if (!repoName.matches("[A-Za-z0-9._-]+")) {
                toast("اسم المستودع مطلوب، واستخدم الإنجليزية والأرقام والشرطة فقط.");
                return;
            }
            if (defaultBranch.isEmpty() ||
                !defaultBranch.matches("[A-Za-z0-9._/-]+") ||
                defaultBranch.startsWith("/") || defaultBranch.endsWith("/") ||
                defaultBranch.contains("..") || defaultBranch.contains("//") ||
                defaultBranch.endsWith(".lock") || defaultBranch.contains("@{")) {
                toast("اسم الفرع غير صالح. جرّب main أو develop.");
                return;
            }
            if (!repoHomepage.isEmpty() &&
                !(repoHomepage.startsWith("https://") || repoHomepage.startsWith("http://"))) {
                toast("رابط المشروع يجب أن يبدأ بـ https:// أو http://.");
                return;
            }
            if (!initialize.isChecked() &&
                (!"main".equals(defaultBranch) || !gitignoreTemplate.isEmpty() || !licenseTemplate.isEmpty())) {
                toast("لإعداد الفرع والقوالب، فعّل إنشاء README أولاً.");
                return;
            }

            dialog.dismiss();
            createRepo(repoName, repoDescription, repoHomepage, defaultBranch,
                privateRepo.isChecked(), initialize.isChecked(),
                issues.isChecked(), projects.isChecked(), wiki.isChecked(),
                gitignoreTemplate, licenseTemplate);
        }));
        dialog.show();
    }

    private CheckBox dialogCheck(String label) {
        CheckBox box = new CheckBox(this);
        box.setText(label);
        box.setTextColor(0xffdcebf0);
        box.setTextSize(14);
        box.setPadding(0, dp(2), 0, dp(2));
        return box;
    }

    private Spinner formSpinner(String[] labels) {
        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
            android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(48));
        params.setMargins(0, dp(2), 0, dp(3));
        spinner.setLayoutParams(params);
        return spinner;
    }

    private String gitignoreTemplate(int position) {
        switch (position) {
            case 1: return "Android";
            case 2: return "Java";
            case 3: return "Python";
            case 4: return "Node";
            case 5: return "Gradle";
            case 6: return "Unity";
            case 7: return "VisualStudioCode";
            default: return "";
        }
    }

    private String licenseTemplate(int position) {
        switch (position) {
            case 1: return "mit";
            case 2: return "apache-2.0";
            case 3: return "gpl-3.0";
            case 4: return "bsd-3-clause";
            case 5: return "unlicense";
            default: return "";
        }
    }

    private void createRepo(String name, String description, String homepage,
                            String defaultBranch, boolean isPrivate, boolean autoInit,
                            boolean hasIssues, boolean hasProjects, boolean hasWiki,
                            String gitignore, String license) {
        if (token.isEmpty()) {
            say("اتصل بحساب GitHub أولاً.");
            return;
        }
        if (!name.matches("[A-Za-z0-9._-]+")) {
            say("اسم المستودع يجب أن يكون بالإنجليزية دون مسافات.");
            return;
        }

        final String auth = token;
        say("جارٍ إنشاء المستودع بالإعدادات المختارة…");
        runTask(() -> {
            JSONObject body = new JSONObject();
            body.put("name", name);
            body.put("description", description);
            body.put("private", isPrivate);
            body.put("auto_init", autoInit);
            body.put("has_issues", hasIssues);
            body.put("has_projects", hasProjects);
            body.put("has_wiki", hasWiki);
            if (!homepage.isEmpty()) body.put("homepage", homepage);
            if (!gitignore.isEmpty()) body.put("gitignore_template", gitignore);
            if (!license.isEmpty()) body.put("license_template", license);

            JSONObject created = request("POST", "/user/repos", body, auth);
            String fullName = created.optString("full_name", "");
            if (fullName.isEmpty()) throw new IOException("أنشأ GitHub المستودع دون إرجاع اسمه الكامل.");

            String branchNote = "";
            String createdDefaultBranch = created.optString("default_branch", "main");
            if (autoInit && !defaultBranch.equals(createdDefaultBranch)) {
                try {
                    String encodedOld = URLEncoder.encode(createdDefaultBranch, "UTF-8");
                    JSONObject defaultRef = request("GET",
                        "/repos/" + fullName + "/git/ref/heads/" + encodedOld, null, auth);
                    String headSha = defaultRef.getJSONObject("object").getString("sha");

                    JSONObject newRef = new JSONObject();
                    newRef.put("ref", "refs/heads/" + defaultBranch);
                    newRef.put("sha", headSha);
                    request("POST", "/repos/" + fullName + "/git/refs", newRef, auth);

                    JSONObject updateDefault = new JSONObject();
                    updateDefault.put("default_branch", defaultBranch);
                    request("PATCH", "/repos/" + fullName, updateDefault, auth);
                } catch (Exception branchError) {
                    branchNote = "\nلكن تعذر تعيين الفرع " + defaultBranch +
                        " تلقائياً. الفرع الافتراضي الحالي: " + createdDefaultBranch +
                        ". التفاصيل: " + branchError.getMessage();
                }
            }

            final String resultNote = branchNote;
            vault.saveSelectedRepo(fullName);
            selectedRepo = fullName;
            getSharedPreferences("project_prefs", MODE_PRIVATE)
                .edit().putString("branch:" + fullName, defaultBranch).apply();
            handler.post(() -> {
                repoLabel.setText("المستودع المحدد: " + fullName);
                say("تم إنشاء المستودع بنجاح واختياره تلقائياً: " + fullName +
                    (resultNote.isEmpty() ? "" : resultNote));
                loadRepos();
            });
        }, "تعذر إنشاء المستودع");
    }
    private void loadRepos() {
        if(token.isEmpty()){say("سجل الدخول أولاً.");return;}
        say("جارٍ تحميل المستودعات...");
        runTask(() -> {
            JSONArray arr=new JSONArray();
            for(int page=1;page<=10;page++){
                JSONArray part=requestArray("/user/repos?visibility=all&affiliation=owner,collaborator,organization_member&per_page=100&sort=updated&page="+page,token);
                for(int i=0;i<part.length();i++)arr.put(part.get(i));
                if(part.length()<100)break;
            }
            repos=arr;handler.post(()->{renderRepos();say("تم تحميل "+repos.length()+" مستودعاً من حسابك.");});
        },"تعذر تحميل المستودعات");
    }
    private JSONArray requestArray(String path,String auth) throws Exception {
        return requestArray(path,auth,true);
    }
    private JSONArray requestArray(String path,String auth,boolean mayRefresh) throws Exception {
        URL url=new URL(API+path);
        HttpURLConnection c=(HttpURLConnection)url.openConnection();
        c.setRequestProperty("User-Agent","Rafiki-GitHub-Android/1.2");
        c.setRequestProperty("Accept","application/vnd.github+json");
        c.setRequestProperty("Authorization","Bearer "+auth);
        c.setConnectTimeout(20000);
        c.setReadTimeout(30000);
        int code=c.getResponseCode();
        InputStream in=code>=200&&code<300?c.getInputStream():c.getErrorStream();
        StringBuilder sb=new StringBuilder();
        if(in!=null) {
            BufferedReader reader=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8));
            String line;
            while((line=reader.readLine())!=null) sb.append(line);
            reader.close();
        }
        c.disconnect();
        if(code==401 && mayRefresh && auth!=null && auth.equals(token) && !vault.readRefreshToken().isEmpty()) {
            refreshOAuthToken();
            return requestArray(path,token,false);
        }
        if(code<200||code>=300) throw new IOException("GitHub HTTP "+code+": "+sb);
        return new JSONArray(sb.toString());
    }
    private void renderRepos() {
        if(repoList==null)return;
        repoList.removeAllViews();
        for(int i=0;i<repos.length();i++){
            JSONObject r=repos.optJSONObject(i);if(r==null)continue;
            final String full=r.optString("full_name");
            LinearLayout item=new LinearLayout(this);item.setOrientation(LinearLayout.VERTICAL);
            item.setPadding(dp(12),dp(8),dp(12),dp(8));item.setBackgroundColor(0xff172832);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(4),0,dp(4));item.setLayoutParams(lp);
            item.addView(text(full,15,0xff66f0ff,true));
            item.addView(text((r.optBoolean("private")?"مستودع خاص":"مستودع عام")+" • "+r.optString("default_branch","main"),12,0xffa9bdc8,false));
            item.setOnClickListener(v->{selectedRepo=full;vault.saveSelectedRepo(full);repoLabel.setText("المستودع المحدد: "+full);say("تم اختيار "+full);});
            repoList.addView(item);
        }
    }
    private void chooseRepo() {
        if(repos.length()==0){loadRepos();say("لا توجد قائمة بعد؛ حدّث المستودعات ثم اختر.");return;}
        String[] labels=new String[repos.length()];
        for(int i=0;i<repos.length();i++){JSONObject r=repos.optJSONObject(i);labels[i]=r.optString("full_name")+(r.optBoolean("private")?" (خاص)":"");}
        new AlertDialog.Builder(this).setTitle("اختر المستودع").setItems(labels,(d,which)->{
            JSONObject r=repos.optJSONObject(which);selectedRepo=r.optString("full_name");
            vault.saveSelectedRepo(selectedRepo);
            repoLabel.setText("المستودع المحدد: "+selectedRepo);
            try{android.content.ClipboardManager cm=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);cm.setPrimaryClip(ClipData.newPlainText("Repository URL",r.optString("html_url")));}catch(Exception ignored){}
            say("تم اختيار المستودع. تم نسخ رابطه إلى الحافظة.");
        }).show();
    }

    private void copySelectedRepo() {
        if (selectedRepo.isEmpty()) { say("اختر مستودعاً أولاً."); return; }
        String url = "https://github.com/" + selectedRepo;
        try { android.content.ClipboardManager cm=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE); cm.setPrimaryClip(ClipData.newPlainText("Repository URL",url)); say("تم نسخ رابط المستودع: " + url); }
        catch(Exception e) { say("تعذر نسخ الرابط."); }
    }

    private void openSelectedRepo() {
        if (selectedRepo.isEmpty()) { say("اختر مستودعاً أولاً."); return; }
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/" + selectedRepo))); }
        catch(Exception e) { say("تعذر فتح GitHub."); }
    }

    private void openUrl(String url) {
        if (url == null || url.trim().isEmpty()) {
            say("الرابط غير متاح.");
            return;
        }
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            say("تعذر فتح الرابط. انسخه وافتحه من المتصفح.");
        }
    }

    @Override protected void onActivityResult(int req,int result,Intent data) {
        super.onActivityResult(req,result,data);
        if(req!=PICK_FILES||result!=RESULT_OK||data==null)return;
        ArrayList<Uri> uris=new ArrayList<>();
        if(data.getClipData()!=null){for(int i=0;i<data.getClipData().getItemCount();i++)uris.add(data.getClipData().getItemAt(i).getUri());}
        else if(data.getData()!=null)uris.add(data.getData());
        if(uris.isEmpty())return;
        say("تم اختيار "+uris.size()+" ملفاً. جارٍ تجهيزها...");
        final String destination=selectedRepo;
        final boolean createReviewRequest = uploadViaPullRequest;
        new Thread(() -> uploadUris(uris,destination,createReviewRequest)).start();
    }

    private static class UploadFile { String path; byte[] bytes; UploadFile(String p,byte[] b){path=p;bytes=b;} }
    private void uploadUris(ArrayList<Uri> uris,String destinationRepo,boolean createReviewRequest) {
        try {
            ArrayList<UploadFile> files=new ArrayList<>();long total=0;HashSet<String> usedPaths=new HashSet<>();
            for(Uri uri:uris) {
                String name=displayName(uri);byte[] data=readUri(uri,25*1024*1024);
                if(name.toLowerCase(Locale.ROOT).endsWith(".zip")) {
                    ZipInputStream zis=new ZipInputStream(new ByteArrayInputStream(data));ZipEntry ze;
                    while((ze=zis.getNextEntry())!=null) {
                        if(ze.isDirectory())continue;
                        String entryPath=safePath(ze.getName());if(entryPath.isEmpty())continue;
                        String folder=name.replaceAll("(?i)[.]zip$","").replaceAll("[^A-Za-z0-9._-]","_");
                        if(folder.isEmpty())folder="archive";
                        String path=uniquePath(folder+"/"+entryPath,usedPaths);
                        ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[8192];int n;
                        while((n=zis.read(buf))>0){out.write(buf,0,n);if(out.size()>20*1024*1024)throw new IOException("ملف داخل ZIP أكبر من 20 MB");}
                        byte[] bytes=out.toByteArray();total+=bytes.length;files.add(new UploadFile(path,bytes));
                        if(files.size()>300||total>70L*1024*1024)throw new IOException("تجاوزت الحزمة الحد: 300 ملف أو 70 MB بعد الفك.");
                    }
                    zis.close();
                } else {
                    total+=data.length;String direct=safePath(name);if(!direct.isEmpty())files.add(new UploadFile(uniquePath(direct,usedPaths),data));
                    if(files.size()>300||total>70L*1024*1024)throw new IOException("تجاوزت الحزمة الحد المسموح.");
                }
            }
            if(files.isEmpty())throw new IOException("لم يتم العثور على ملفات قابلة للرفع.");
            final String targetRepo=destinationRepo;
            String[] pair=targetRepo.split("/",2);if(pair.length!=2)throw new IOException("اختر مستودعاً صحيحاً أولاً.");String owner=pair[0],repo=pair[1];
            JSONObject meta=request("GET","/repos/"+owner+"/"+repo,null,token);
            String branch=meta.optString("default_branch","");
            String chosenBranch=getSharedPreferences("project_prefs",MODE_PRIVATE).getString("branch:"+targetRepo,"");
            if(!chosenBranch.isEmpty()) branch=chosenBranch;
            if(branch.isEmpty()) branch="main";

            String parent="";
            String baseTree="";
            boolean emptyRepository=false;
            try {
                JSONObject ref=request("GET","/repos/"+owner+"/"+repo+"/git/ref/heads/"+URLEncoder.encode(branch,"UTF-8"),null,token);
                parent=ref.getJSONObject("object").getString("sha");
                JSONObject parentCommit=request("GET","/repos/"+owner+"/"+repo+"/git/commits/"+parent,null,token);
                baseTree=parentCommit.getJSONObject("tree").getString("sha");
            } catch(IOException missingRef) {
                // A new repository created without README has no branch or commit yet.
                if(meta.optString("default_branch","").isEmpty()) {
                    emptyRepository=true;
                    createReviewRequest=false;
                } else {
                    throw missingRef;
                }
            }

            JSONArray tree=new JSONArray();
            int count=0;
            for(UploadFile f:files) {
                JSONObject blob=new JSONObject();
                blob.put("content",Base64.encodeToString(f.bytes,Base64.NO_WRAP));
                blob.put("encoding","base64");
                JSONObject made=request("POST","/repos/"+owner+"/"+repo+"/git/blobs",blob,token);
                JSONObject entry=new JSONObject();
                entry.put("path",f.path);
                entry.put("mode","100644");
                entry.put("type","blob");
                entry.put("sha",made.getString("sha"));
                tree.put(entry);
                count++;
                final int done=count,all=files.size();
                handler.post(()->say("رفع الملفات إلى GitHub: "+done+" / "+all+"\n"+f.path));
            }

            JSONObject treeBody=new JSONObject();
            if(!baseTree.isEmpty()) treeBody.put("base_tree",baseTree);
            treeBody.put("tree",tree);
            JSONObject newTree=request("POST","/repos/"+owner+"/"+repo+"/git/trees",treeBody,token);

            JSONObject commitBody=new JSONObject();
            commitBody.put("message","رفع ملفات المشروع عبر رفيقي GitHub");
            commitBody.put("tree",newTree.getString("sha"));
            if(!parent.isEmpty()) commitBody.put("parents",new JSONArray().put(parent));
            JSONObject newCommit=request("POST","/repos/"+owner+"/"+repo+"/git/commits",commitBody,token);

            String targetBranch=branch;
            if(emptyRepository) {
                JSONObject createRef=new JSONObject();
                createRef.put("ref","refs/heads/"+branch);
                createRef.put("sha",newCommit.getString("sha"));
                request("POST","/repos/"+owner+"/"+repo+"/git/refs",createRef,token);
                try {
                    JSONObject defaultBranchUpdate=new JSONObject();
                    defaultBranchUpdate.put("default_branch",branch);
                    request("PATCH","/repos/"+owner+"/"+repo,defaultBranchUpdate,token);
                } catch(Exception ignored) {
                    // GitHub may set the first branch as default automatically.
                }
            } else if(createReviewRequest) {
                targetBranch="rafiki/upload-"+new java.text.SimpleDateFormat("yyyyMMdd-HHmmss",Locale.US).format(new java.util.Date());
                JSONObject createRef=new JSONObject();
                createRef.put("ref","refs/heads/"+targetBranch);
                createRef.put("sha",newCommit.getString("sha"));
                request("POST","/repos/"+owner+"/"+repo+"/git/refs",createRef,token);
            } else {
                JSONObject patch=new JSONObject();
                patch.put("sha",newCommit.getString("sha"));
                patch.put("force",false);
                request("PATCH","/repos/"+owner+"/"+repo+"/git/refs/heads/"+URLEncoder.encode(branch,"UTF-8"),patch,token);
            }

            if(createReviewRequest && !emptyRepository) {
                String compareUrl="https://github.com/"+targetRepo+"/compare/"+branch+"..."+targetBranch;
                try {
                    JSONObject pull=new JSONObject();
                    pull.put("title","رفع ملفات المشروع عبر رفيقي");
                    pull.put("head",targetBranch);
                    pull.put("base",branch);
                    pull.put("body","تم رفع "+files.size()+" ملفاً (بعد فك الضغط إن وُجد) إلى فرع منفصل بواسطة تطبيق رفيقي. راجع التغييرات قبل الدمج.");
                    JSONObject prResult=request("POST","/repos/"+owner+"/"+repo+"/pulls",pull,token);
                    String prUrl=prResult.optString("html_url",compareUrl);
                    final String completedBranch=targetBranch;
                    handler.post(()->{
                        say("اكتمل الرفع بأمان: "+files.size()+" ملفاً إلى الفرع "+completedBranch+
                            "\nتم إنشاء طلب مراجعة قبل دمج التغييرات:\n"+prUrl);
                        new AlertDialog.Builder(this)
                            .setTitle("تم الرفع وإنشاء طلب مراجعة")
                            .setMessage(prUrl)
                            .setPositiveButton("فتح طلب المراجعة",(d,w)->openUrl(prUrl))
                            .setNegativeButton("إغلاق",null)
                            .show();
                    });
                } catch(Exception prError) {
                    final String uploadedBranch=targetBranch;
                    handler.post(()->{
                        say("تم رفع الملفات إلى الفرع "+uploadedBranch+
                            "، لكن تعذر إنشاء Pull Request تلقائياً. افتح الرابط للمقارنة:\n"+compareUrl+
                            "\nالسبب: "+prError.getMessage());
                        new AlertDialog.Builder(this)
                            .setTitle("تم الرفع لكن طلب المراجعة لم يُنشأ")
                            .setMessage(compareUrl+"\n\n"+prError.getMessage())
                            .setPositiveButton("فتح المقارنة",(d,w)->openUrl(compareUrl))
                            .setNegativeButton("إغلاق",null)
                            .show();
                    });
                }
            } else {
                final String completionMessage=emptyRepository
                    ? "المستودع كان فارغاً؛ أنشأنا أول commit والفرع "+branch+" ورفعنا "+files.size()+" ملفاً."
                    : "اكتمل الرفع المباشر إلى الفرع "+branch+" بعدد "+files.size()+" ملفاً.";
                final String completedBranch=targetBranch;
                handler.post(()->say(completionMessage+"\nhttps://github.com/"+targetRepo+"/tree/"+completedBranch));
            }
        } catch(Exception e) { handler.post(()->say("فشل الرفع: "+e.getMessage())); }
    }
    private byte[] readUri(Uri uri,int max) throws Exception {
        try(InputStream in=getContentResolver().openInputStream(uri);ByteArrayOutputStream out=new ByteArrayOutputStream()){
            if(in==null)throw new IOException("تعذر فتح الملف");
            byte[] b=new byte[8192];int n;while((n=in.read(b))>0){out.write(b,0,n);if(out.size()>max)throw new IOException("الملف أكبر من 25 MB؛ قسّم ملفات ZIP.");}
            return out.toByteArray();
        }
    }
    private String displayName(Uri uri) {
        String result="upload.bin";
        try(Cursor c=getContentResolver().query(uri,null,null,null,null)){
            if(c!=null&&c.moveToFirst()){int i=c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);if(i>=0)result=c.getString(i);}
        }catch(Exception ignored){}
        return result;
    }
    private String uniquePath(String path,HashSet<String> used) {
        if(used.add(path))return path;
        int slash=path.lastIndexOf("/"),dot=path.lastIndexOf(".");
        String base=dot>slash?path.substring(0,dot):path,ext=dot>slash?path.substring(dot):"";
        int n=2;String candidate;
        do{candidate=base+" ("+(n++)+")"+ext;}while(!used.add(candidate));
        return candidate;
    }
    private String safePath(String raw) {
        if(raw==null || raw.indexOf('\0')>=0) return "";
        String p=raw.replace('\\','/');
        while(p.startsWith("/")) p=p.substring(1);
        ArrayList<String> parts=new ArrayList<>();
        for(String part:p.split("/")) {
            if(part.isEmpty() || part.equals(".")) continue;
            if(part.equals("..") || part.equalsIgnoreCase(".git")) return "";
            parts.add(part);
        }
        return parts.isEmpty() ? "" : android.text.TextUtils.join("/",parts);
    }
}