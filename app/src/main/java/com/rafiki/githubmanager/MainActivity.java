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
    private Button uploadButton, resumeUploadButton, discardUploadButton;
    private boolean uploadViaPullRequest = true;
    private boolean pendingExtractZip = true;
    private TextView uploadProgressText;
    private ProgressBar uploadProgressBar;
    private volatile int lastUploadPercent = 0;
    private String pendingDestinationFolder = "";
    private String managerVerifiedToken = "";
    private volatile boolean managerSessionCheckRunning = false;
    private final java.util.concurrent.atomic.AtomicBoolean uploadRunning = new java.util.concurrent.atomic.AtomicBoolean(false);
    private static final String UPLOAD_PREFS = "rafiki_upload_checkpoint";
    private static final String UPLOAD_KEY = "pending_upload";
    private JSONArray repos = new JSONArray();
    private LinearLayout repoList;
    private static final String REDIRECT_URI = "rafikigithubbeta://oauth";

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        vault = new TokenVault(this);
        token = vault.read();
        selectedRepo = vault.readSelectedRepo();
        buildUi();
        updatePendingUploadButtons();
        if (!selectedRepo.isEmpty()) repoLabel.setText("المستودع المحفوظ: " + selectedRepo);
    }

    @Override protected void onResume() {
        super.onResume();
        if (vault == null) return;
        token = vault.read();
        selectedRepo = vault.readSelectedRepo();
        if (repoLabel != null) repoLabel.setText(selectedRepo.isEmpty()
            ? "لم يتم اختيار مستودع" : "المستودع المحدد: " + selectedRepo);
        if (token.isEmpty()) {
            managerVerifiedToken = "";
            if (loginLabel != null) loginLabel.setText("غير متصل — افتح إعدادات GitHub لإضافة مفتاح الدخول");
            return;
        }
        if (!token.equals(managerVerifiedToken) && !managerSessionCheckRunning) {
            managerSessionCheckRunning = true;
            final String auth = token;
            new Thread(() -> {
                try {
                    JSONObject me = request("GET", "/user", null, auth);
                    String login = me.optString("login", "");
                    if (login.isEmpty()) throw new IOException("لم يرجع GitHub اسم الحساب.");
                    managerVerifiedToken = token;
                    handler.post(() -> {
                        if (loginLabel != null) loginLabel.setText("متصل فعلياً: @" + login);
                        say("تم التحقق من اتصال GitHub.");
                        loadRepos();
                    });
                } catch (Exception e) {
                    handler.post(() -> {
                        if (loginLabel != null) loginLabel.setText("تعذر التحقق من جلسة GitHub — راجع الإعدادات.");
                        say("فشل التحقق من الاتصال: " + e.getMessage());
                    });
                } finally {
                    managerSessionCheckRunning = false;
                }
            }).start();
        }
    }

    private void buildUi() {
        getWindow().setStatusBarColor(0xff0c1218);
        getWindow().setNavigationBarColor(0xff0c1218);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(dp(16), dp(16), dp(16), dp(26));
        root.setBackgroundColor(0xff0c1218);
        scroll.addView(root);
        setContentView(scroll);

        LinearLayout hero = screenCard(root, 0xff123541);
        TextView brand = text("رفيقي", 28, 0xffe9feff, true);
        brand.setGravity(Gravity.RIGHT);
        hero.addView(brand);
        hero.addView(text("إدارة مستودعات GitHub ورفع ملفاتك من الهاتف", 13, 0xffb9dce1, false));
        TextView version = text("مدير مشاريع خفيف • Android 9+", 11, 0xff91bdc5, false);
        version.setPadding(0, dp(5), 0, 0);
        hero.addView(version);

        LinearLayout account = screenCard(root, 0xff14232d);
        addCardHeading(account, "الحساب");
        loginLabel = text(token.isEmpty() ? "غير متصل — أضف مفتاح GitHub من الإعدادات" :
            "جلسة محفوظة — جارٍ التحقق من الحساب", 13, 0xffc4d7de, false);
        account.addView(loginLabel);
        Button settings = screenButton("⚙ إعدادات الحساب والمفتاح", false);
        account.addView(settings);
        settings.setOnClickListener(v -> openSettings());

        LinearLayout project = screenCard(root, 0xff14232d);
        addCardHeading(project, "المستودع والعمل");
        repoLabel = text(selectedRepo.isEmpty() ? "لم يتم اختيار مستودع" : "المستودع المحدد: " + selectedRepo,
            14, 0xffbceaf0, true);
        project.addView(repoLabel);
        repoList = new LinearLayout(this);
        repoList.setOrientation(LinearLayout.VERTICAL);
        project.addView(repoList);
        addButtonPair(project, "تحديث القائمة", v -> loadRepos(), "اختيار مستودع", v -> chooseRepo());
        addButtonPair(project, "فتح المستودع", v -> openSelectedRepo(), "نسخ الرابط", v -> copySelectedRepo());
        Button create = screenButton("＋ إنشاء مستودع جديد", false);
        project.addView(create);
        create.setOnClickListener(v -> showCreateRepoDialog());

        LinearLayout upload = screenCard(root, 0xff162a34);
        addCardHeading(upload, "رفع الملفات");
        upload.addView(text("اختر ملفات متعددة أو ملف ZIP. سيحفظ التطبيق التقدم محلياً كي تتمكن من الاستكمال بعد انقطاع الاتصال.",
            12, 0xffa9bdc8, false));
        uploadButton = screenButton("＋ اختيار ملفات للرفع", true);
        upload.addView(uploadButton);
        uploadButton.setOnClickListener(v -> showUploadSetupDialog());

        uploadProgressText = text("جاهز لرفع الملفات", 12, 0xffc8dce2, true);
        uploadProgressText.setPadding(0, dp(12), 0, dp(5));
        upload.addView(uploadProgressText);
        uploadProgressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        uploadProgressBar.setMax(100);
        uploadProgressBar.setProgress(0);
        uploadProgressBar.setIndeterminate(false);
        uploadProgressBar.setProgressTintList(android.content.res.ColorStateList.valueOf(0xff36c7d4));
        uploadProgressBar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff30434d));
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(-1, dp(9));
        progressParams.setMargins(0, dp(3), 0, dp(8));
        upload.addView(uploadProgressBar, progressParams);

        resumeUploadButton = screenButton("استكمال الرفع المحفوظ", false);
        upload.addView(resumeUploadButton);
        resumeUploadButton.setOnClickListener(v -> resumePendingUpload());
        discardUploadButton = screenButton("إلغاء الرفع وحذف الملفات المؤقتة", false);
        upload.addView(discardUploadButton);
        discardUploadButton.setOnClickListener(v -> confirmDiscardPendingUpload());
        upload.addView(text("حدود الحماية: 25 MB لكل ملف مصدر، و70 MB بعد فك ZIP، و300 ملف كحد أقصى. يمكنك رفع ZIP كما هو دون فكّه.",
            11, 0xff91aab5, false));

        LinearLayout stateCard = screenCard(root, 0xff14232d);
        addCardHeading(stateCard, "حالة التطبيق");
        status = text("جاهز. سجّل الدخول ثم اختر مستودعاً.", 13, 0xffc4d7de, false);
        stateCard.addView(status);
        TextView note = text("الأمان: تُحفظ جلسة GitHub مشفرة باستخدام Android Keystore. لا تشارك مفتاحك مع أي شخص. يحتاج التطبيق اتصال إنترنت للوصول إلى GitHub.",
            11, 0xff8197a3, false);
        note.setPadding(dp(3), dp(3), dp(3), 0);
        root.addView(note);
    }

    private LinearLayout screenCard(LinearLayout root, int color) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setPadding(dp(14), dp(13), dp(14), dp(13));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(17));
        card.setBackground(bg);
        card.setElevation(dp(2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 0, 0, dp(12));
        root.addView(card, lp);
        return card;
    }

    private void addCardHeading(LinearLayout card, String title) {
        TextView heading = text(title, 17, 0xff66e7f2, true);
        heading.setPadding(0, 0, 0, dp(7));
        card.addView(heading);
    }

    private Button screenButton(String title, boolean primary) {
        Button b = new Button(this);
        b.setText(title);
        b.setTextSize(13);
        b.setAllCaps(false);
        b.setMinHeight(dp(46));
        b.setTextColor(primary ? 0xffe8fcff : 0xffd9e8ed);
        b.setPadding(dp(8), dp(4), dp(8), dp(4));
        android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
        bg.setColor(primary ? 0xff12616b : 0xff263a45);
        bg.setCornerRadius(dp(12));
        b.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(48));
        lp.setMargins(0, dp(4), 0, dp(4));
        b.setLayoutParams(lp);
        return b;
    }

    private void addButtonPair(LinearLayout parent, String first, View.OnClickListener firstAction,
                               String second, View.OnClickListener secondAction) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.setMargins(0, dp(3), 0, dp(3));
        parent.addView(row, rowParams);
        Button a = screenButton(first, false);
        Button b = screenButton(second, false);
        a.setOnClickListener(firstAction);
        b.setOnClickListener(secondAction);
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, dp(46), 1);
        half.setMargins(0, 0, dp(5), 0);
        row.addView(a, half);
        LinearLayout.LayoutParams otherHalf = new LinearLayout.LayoutParams(0, dp(46), 1);
        otherHalf.setMargins(dp(5), 0, 0, 0);
        row.addView(b, otherHalf);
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

    private JSONObject request(String method,String path,JSONObject body) throws Exception {
        return request(method,path,body,token,true);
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

    private void openSettings() {
        startActivity(new Intent(this, SettingsActivity.class));
    }

    private void showCreateRepoDialog() {
        if (token.isEmpty()) {
            say("افتح الإعدادات واتصل بحساب GitHub أولاً.");
            openSettings();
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
                issues.isChecked(), projects.isChecked(), wiki.isChecked(),                gitignoreTemplate, licenseTemplate);        }));        dialog.show();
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
        if(token.isEmpty()){say("افتح الإعدادات واتصل بحساب GitHub أولاً.");openSettings();return;}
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
        if(token.isEmpty()){openSettings();return;}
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

    private void showUploadSetupDialog() {
        if (token.isEmpty()) { say("افتح الإعدادات واتصل بحساب GitHub أولاً."); openSettings(); return; }
        if (selectedRepo.isEmpty()) { say("اختر المستودع الهدف أولاً."); return; }
        if (readPendingUpload() != null) {
            toast("توجد عملية رفع معلقة. استكملها أو ألغها قبل بدء رفع جديد.");
            updatePendingUploadButtons();
            return;
        }

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(14), dp(8), dp(14), dp(4));

        form.addView(text("المجلد الذي ستوضع بداخله الملفات في المستودع", 13, 0xffdcebf0, false));
        EditText folderInput = edit("مثال: uploads/my-files");
        folderInput.setText("uploads/" + new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()));
        folderInput.setTextDirection(View.TEXT_DIRECTION_LTR);
        form.addView(folderInput);

        TextView modeLabel = text("طريقة الرفع", 13, 0xffdcebf0, false);
        modeLabel.setPadding(0, dp(8), 0, 0);
        form.addView(modeLabel);
        RadioGroup modes = new RadioGroup(this);
        modes.setOrientation(RadioGroup.VERTICAL);
        modes.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        RadioButton safeMode = new RadioButton(this);
        safeMode.setText("آمن: فرع منفصل + طلب مراجعة قبل الدمج");
        safeMode.setTextColor(0xffdcebf0);
        safeMode.setChecked(true);
        RadioButton directMode = new RadioButton(this);
        directMode.setText("مباشر: تحديث فرع العمل الحالي");
        directMode.setTextColor(0xffdcebf0);
        modes.addView(safeMode);
        modes.addView(directMode);
        form.addView(modes);

        CheckBox extractZipCheck = new CheckBox(this);
        extractZipCheck.setText("فك محتويات ZIP داخل مجلدات فرعية (أزل العلامة لرفع ZIP كما هو)");
        extractZipCheck.setTextColor(0xffdcebf0);
        extractZipCheck.setButtonTintList(android.content.res.ColorStateList.valueOf(0xff36c7d4));
        extractZipCheck.setChecked(true);
        form.addView(extractZipCheck);

        form.addView(text("عند فك ZIP يُحسب الحجم بعد فك الضغط، وليس حجم الملف المضغوط فقط. إذا كان أرشيف 4 MB يحتوي على أكثر من 70 MB بعد الفك، أزل العلامة لرفعه كملف ZIP واحد.", 12, 0xff91aab5, false));

        new AlertDialog.Builder(this)
            .setTitle("إعداد عملية الرفع")
            .setView(form)
            .setNegativeButton("إلغاء", null)
            .setPositiveButton("اختيار عدة ملفات", (dialog, which) -> {
                String rawFolder = folderInput.getText().toString().trim();
                String safeFolder = safePath(rawFolder);
                if (safeFolder.isEmpty() || !safeFolder.equals(rawFolder)) {
                    toast("اكتب مسار مجلد صالحاً مثل uploads/my-files، دون .. أو .git.");
                    return;
                }
                pendingDestinationFolder = safeFolder;
                uploadViaPullRequest = safeMode.isChecked();
                pendingExtractZip = extractZipCheck.isChecked();
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.setType("*/*");
                intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
                startActivityForResult(intent, PICK_FILES);
            })
            .show();
    }

    @Override protected void onActivityResult(int req,int result,Intent data) {
        super.onActivityResult(req,result,data);
        if(req!=PICK_FILES || result!=RESULT_OK || data==null) return;

        // Some Android document providers return the selection in ClipData,
        // while others also populate data.getData(). Keep each URI only once.
        ArrayList<Uri> uris = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        if(data.getClipData()!=null) {
            for(int i=0;i<data.getClipData().getItemCount();i++)
                addSelectedUri(uris,seen,data.getClipData().getItemAt(i).getUri());
        }
        if(data.getData()!=null) addSelectedUri(uris,seen,data.getData());
        if(uris.isEmpty()) return;
        if(uris.size()>300) {
            toast("يمكنك تحديد 300 ملف كحد أقصى في الدفعة الواحدة.");
            return;
        }
        showSelectedFilesConfirmation(uris,data.getFlags());
    }

    private void addSelectedUri(ArrayList<Uri> uris, HashSet<String> seen, Uri uri) {
        if(uri==null) return;
        String key=uri.toString();
        if(seen.add(key)) uris.add(uri);
    }

    private void showSelectedFilesConfirmation(ArrayList<Uri> uris, int resultFlags) {
        StringBuilder names = new StringBuilder();
        int previewLimit = Math.min(uris.size(),12);
        for(int i=0;i<previewLimit;i++) {
            names.append("• ").append(displayName(uris.get(i))).append("\n");
        }
        if(uris.size()>previewLimit)
            names.append("… و").append(uris.size()-previewLimit).append(" ملفات أخرى");
        String message = "تم تحديد "+uris.size()+" ملفاً. ستُرفع كلها في دفعة واحدة داخل مجلد "+pendingDestinationFolder+
            ". الملفات المضغوطة ZIP ستُفك داخل مجلدات فرعية.\n\n"+names+
            "\nهل تريد بدء الرفع؟";
        new AlertDialog.Builder(this)
            .setTitle("تأكيد الملفات المحددة")
            .setMessage(message)
            .setNegativeButton("رجوع", (dialog,which) -> say("لم يبدأ الرفع. يمكنك إعادة اختيار الملفات."))
            .setPositiveButton("رفع "+uris.size()+" ملف", (dialog,which) -> {
                int permissionFlags = resultFlags & Intent.FLAG_GRANT_READ_URI_PERMISSION;
                for(Uri uri:uris) {
                    try {
                        if((resultFlags & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)!=0 &&
                           permissionFlags!=0)
                            getContentResolver().takePersistableUriPermission(uri,permissionFlags);
                    } catch(Exception ignored) {
                        // The selected files are copied into app-private storage before network upload.
                    }
                }
                beginUpload(uris, selectedRepo, pendingDestinationFolder, uploadViaPullRequest);
            })
            .show();
    }

    private android.content.SharedPreferences uploadPreferences() {
        return getSharedPreferences(UPLOAD_PREFS, MODE_PRIVATE);
    }

    private JSONObject readPendingUpload() {
        try {
            String raw = uploadPreferences().getString(UPLOAD_KEY, "");
            return raw.isEmpty() ? null : new JSONObject(raw);
        } catch(Exception e) {
            return null;
        }
    }

    private void savePendingUpload(JSONObject state) throws Exception {
        if(!uploadPreferences().edit().putString(UPLOAD_KEY, state.toString()).commit())
            throw new IOException("تعذر حفظ نقطة استكمال الرفع على الهاتف.");
        handler.post(this::updatePendingUploadButtons);
    }

    private void updateUploadProgress(int percent, String message, boolean indeterminate) {
        final int safe = Math.max(0, Math.min(100, percent));
        if (!indeterminate) lastUploadPercent = Math.max(lastUploadPercent, safe);
        Runnable update = () -> {
            if (uploadProgressText != null) uploadProgressText.setText(message);
            if (uploadProgressBar != null) {
                uploadProgressBar.setVisibility(View.VISIBLE);
                uploadProgressBar.setIndeterminate(indeterminate);
                if (!indeterminate) uploadProgressBar.setProgress(safe);
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) update.run();
        else handler.post(update);
    }

    private String megabytes(long bytes) {
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
    }

    private void updatePendingUploadButtons() {
        if(resumeUploadButton==null || discardUploadButton==null) return;
        JSONObject state = readPendingUpload();
        boolean pending = state != null;
        boolean running = uploadRunning.get();
        resumeUploadButton.setVisibility(pending ? View.VISIBLE : View.GONE);
        discardUploadButton.setVisibility(pending ? View.VISIBLE : View.GONE);
        resumeUploadButton.setEnabled(pending && !running);
        discardUploadButton.setEnabled(pending && !running);
        if(pending) {
            JSONObject done = state.optJSONObject("uploaded_blobs");
            int completed = done==null ? 0 : done.length();
            resumeUploadButton.setText(running ? "الرفع جارٍ الآن…" :
                "استكمال الرفع المحفوظ (" + completed + " ملف مكتمل)");
            if (!running && uploadProgressText != null && lastUploadPercent == 0) {
                uploadProgressText.setText("عملية محفوظة — " + completed +
                    " ملفاً رُفع إلى GitHub. اضغط استكمال للمتابعة.");
            }
        } else if (uploadProgressText != null && !uploadRunning.get() && lastUploadPercent < 100) {
            uploadProgressText.setText("جاهز لرفع الملفات");
            if (uploadProgressBar != null) {
                uploadProgressBar.setIndeterminate(false);
                uploadProgressBar.setProgress(0);
            }
        }
    }

    private File uploadQueueRoot() throws IOException {
        File root = new File(getFilesDir(), "rafiki_upload_queue");
        if(!root.exists() && !root.mkdirs()) throw new IOException("تعذر إنشاء مساحة حفظ الرفع على الهاتف.");
        return root;
    }

    private File uploadSessionDirectory(JSONObject state) throws IOException {
        String id = state.optString("session_id", "");
        if(id.isEmpty() || id.contains("/") || id.contains(".."))
            throw new IOException("معرّف جلسة الرفع غير صالح.");
        File dir = new File(uploadQueueRoot(), id);
        if(!dir.exists() && !dir.mkdirs()) throw new IOException("تعذر إنشاء مجلد عملية الرفع.");
        return dir;
    }

    private void beginUpload(ArrayList<Uri> uris, String destinationRepo, String folder, boolean review) {
        if(readPendingUpload()!=null) {
            toast("توجد عملية رفع معلقة؛ استكملها أو ألغها أولاً.");
            return;
        }
        try {
            String sessionId = new java.text.SimpleDateFormat("yyyyMMddHHmmss", Locale.US).format(new Date()) +
                "-" + UUID.randomUUID().toString().substring(0,8);
            JSONObject state = new JSONObject();
            state.put("session_id",sessionId);
            state.put("repo",destinationRepo);
            state.put("folder",folder);
            state.put("review",review);
            state.put("extract_zip",pendingExtractZip);
            state.put("phase","staging");
            state.put("sources",new JSONArray());
            state.put("uploaded_blobs",new JSONObject());
            state.put("created_at",System.currentTimeMillis());
            for(int i=0;i<uris.size();i++) {
                JSONObject source = new JSONObject();
                source.put("uri",uris.get(i).toString());
                source.put("name",displayName(uris.get(i)));
                source.put("local_name","source_"+i+".bin");
                source.put("staged",false);
                state.getJSONArray("sources").put(source);
            }
            savePendingUpload(state);
            launchPendingUpload(state);
        } catch(Exception e) {
            say("تعذر بدء عملية الرفع: " + e.getMessage());
        }
    }

    private void resumePendingUpload() {
        JSONObject state = readPendingUpload();
        if(state==null) {
            toast("لا توجد عملية رفع معلقة.");
            updatePendingUploadButtons();
            return;
        }
        if(token.isEmpty()) {
            say("سجّل الدخول إلى GitHub أولاً ثم استكمل الرفع.");
            return;
        }
        launchPendingUpload(state);
    }

    private void launchPendingUpload(JSONObject state) {
        if(token.isEmpty()) { say("الاتصال بحساب GitHub مطلوب لاستكمال الرفع."); return; }
        if(!uploadRunning.compareAndSet(false,true)) {
            say("هناك عملية رفع تعمل حالياً.");
            return;
        }
        updatePendingUploadButtons();
        lastUploadPercent = 0;
        updateUploadProgress(2, "بدء تجهيز الملفات والتحقق من نقطة التوقف…", true);
        say("جارٍ تجهيز الملفات والتحقق من نقطة التوقف…");
        new Thread(() -> {
            try {
                uploadUris(null, state.getString("repo"), state.optBoolean("review",true), state.getString("folder"), state);
            } catch(Exception e) {
                try { savePendingUpload(state); } catch(Exception ignored) {}
                String detail = e.getMessage()==null ? "سبب غير معروف" : e.getMessage();
                handler.post(() -> {
                    updatePendingUploadButtons();
                    updateUploadProgress(lastUploadPercent, "توقف الرفع عند " + lastUploadPercent +
                        "% — التقدم محفوظ. السبب: " + detail, false);
                    say("توقف الرفع مع الاحتفاظ بالتقدم والملفات المؤقتة. السبب: " + detail +
                        "\nيمكنك استكمال الرفع بعد معالجة السبب.");
                });
            } finally {
                uploadRunning.set(false);                handler.post(this::updatePendingUploadButtons);
            }        }).start();
    }

    private void confirmDiscardPendingUpload() {
        if(uploadRunning.get()) {
            toast("لا يمكن إلغاء العملية أثناء إرسال ملف. انتظر حتى تتوقف أو ينقطع الاتصال.");
            return;
        }
        JSONObject state = readPendingUpload();
        if(state==null) { updatePendingUploadButtons(); return; }
        new AlertDialog.Builder(this)
            .setTitle("إلغاء عملية الرفع؟")
            .setMessage("سيحذف التطبيق الملفات المؤقتة ونقاط التقدم المحلية. الفروع والملفات التي سبق رفعها إلى GitHub لن تُحذف تلقائياً.")
            .setPositiveButton("إلغاء العملية",(d,w)->discardPendingUpload())
            .setNegativeButton("الاحتفاظ بها",null)
            .show();
    }

    private void discardPendingUpload() {
        if(uploadRunning.get()) {
            toast("عملية الرفع تعمل الآن؛ لا يمكن حذف ملفاتها المؤقتة.");
            return;
        }
        JSONObject state = readPendingUpload();
        if(state!=null) {
            releaseSourcePermissions(state);
            try { deleteRecursively(uploadSessionDirectory(state)); } catch(Exception ignored) {}
        }
        uploadPreferences().edit().remove(UPLOAD_KEY).commit();
        updatePendingUploadButtons();        say("تم حذف نقطة الاستكمال والملفات المؤقتة. أي فرع سبق رفعه إلى GitHub بقي كما هو.");
    }

    private void releaseSourcePermissions(JSONObject state) {
        JSONArray sources = state.optJSONArray("sources");
        if(sources==null) return;
        for(int i=0;i<sources.length();i++) {
            JSONObject item = sources.optJSONObject(i);
            if(item==null) continue;
            try {
                getContentResolver().releasePersistableUriPermission(
                    Uri.parse(item.optString("uri")), Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch(Exception ignored) {}
        }
    }

    private void deleteRecursively(File file) {
        if(file==null || !file.exists()) return;
        if(file.isDirectory()) {
            File[] children=file.listFiles();
            if(children!=null) for(File child:children) deleteRecursively(child);
        }
        file.delete();
    }

    private void completePendingUpload(JSONObject state, String message, String url) {
        updateUploadProgress(100, "اكتمل الرفع بنجاح — 100%", false);
        releaseSourcePermissions(state);
        try { deleteRecursively(uploadSessionDirectory(state)); } catch(Exception ignored) {}
        uploadPreferences().edit().remove(UPLOAD_KEY).commit();
        handler.post(() -> {
            updatePendingUploadButtons();
            say(message + (url==null || url.isEmpty() ? "" : "\n"+url));
            if(url!=null && !url.isEmpty()) {
                new AlertDialog.Builder(this)
                    .setTitle("اكتمل رفع الملفات")
                    .setMessage(message + "\n\n" + url)
                    .setPositiveButton("فتح في GitHub",(d,w)->openUrl(url))
                    .setNegativeButton("إغلاق",null)
                    .show();
            }
        });
    }

    private void stagePendingSources(JSONObject state) throws Exception {
        JSONArray sources = state.getJSONArray("sources");
        File sessionDir = uploadSessionDirectory(state);
        long total = 0;
        updateUploadProgress(3, "تجهيز الملفات المصدرية (0 من " + sources.length() + ")", false);
        for(int i=0;i<sources.length();i++) {
            JSONObject source = sources.getJSONObject(i);
            String localName = source.getString("local_name");
            updateUploadProgress(3 + (int)(15.0 * i / Math.max(1, sources.length())),
                "تجهيز الملف " + (i+1) + " من " + sources.length() + ": " + source.optString("name","ملف"), false);
            File destination = new File(sessionDir,localName);
            if(destination.exists() && destination.isFile() && !source.optBoolean("staged",false)) {
                // The app may have closed after the atomic rename but before saving the flag.
                source.put("staged",true);
                source.put("size",destination.length());
                savePendingUpload(state);
            }
            if(source.optBoolean("staged",false) && destination.exists()) {
                total += destination.length();
                continue;
            }

            Uri uri = Uri.parse(source.getString("uri"));
            File temporary = new File(sessionDir,localName+".part");
            try(InputStream in=getContentResolver().openInputStream(uri);
                FileOutputStream out=new FileOutputStream(temporary)) {
                if(in==null) throw new IOException("تعذر قراءة الملف "+source.optString("name"));
                byte[] buffer=new byte[8192];
                int n;
                long fileSize=0;
                while((n=in.read(buffer))>0) {
                    fileSize += n;
                    total += n;
                    if(fileSize>25L*1024*1024 || total>70L*1024*1024)
                        throw new IOException("حد الرفع: 25 MB لكل ملف و70 MB إجمالاً. قسّم الملفات إلى دفعات أصغر.");
                    out.write(buffer,0,n);
                }
                out.flush();
                if(!temporary.renameTo(destination))
                    throw new IOException("تعذر حفظ الملف مؤقتاً على الهاتف.");
                source.put("staged",true);
                source.put("size",fileSize);
                savePendingUpload(state);
                updateUploadProgress(3 + (int)(15.0 * (i+1) / Math.max(1, sources.length())),
                    "اكتمل تجهيز " + (i+1) + " من " + sources.length() + " ملفات", false);
            } catch(Exception e) {
                temporary.delete();
                throw new IOException("تعذر حفظ الملف المصدر "+source.optString("name")+" للاستكمال: "+e.getMessage());
            }
        }
        state.put("phase","staged");
        savePendingUpload(state);
        updateUploadProgress(20, "اكتمل تجهيز الملفات — فحص محتويات ZIP…", true);
    }
    private static class UploadFile { String path; byte[] bytes; UploadFile(String p,byte[] b){path=p;bytes=b;} }
    private void uploadUris(ArrayList<Uri> unusedUris, String destinationRepo,
                            boolean createReviewRequest, String folder, JSONObject state) throws Exception {
        stagePendingSources(state);
        ArrayList<UploadFile> files = prepareStagedUploadFiles(state);
        if(files.isEmpty()) throw new IOException("لم يتم العثور على ملفات قابلة للرفع.");

        String[] ownerRepo = destinationRepo.split("/", 2);
        if(ownerRepo.length!=2) throw new IOException("اسم المستودع الهدف غير صالح.");
        String owner = ownerRepo[0], repoName = ownerRepo[1];

        JSONObject meta = requestWithRetry("GET", "/repos/"+destinationRepo, null);
        long repoId = meta.optLong("id", -1);
        if(state.has("repo_id") && state.optLong("repo_id",-1)!=repoId)
            throw new IOException("المستودع الهدف لا يطابق عملية الرفع المحفوظة.");
        state.put("repo_id", repoId);

        String branch = state.optString("branch","");
        if(branch.isEmpty()) {
            branch = getSharedPreferences("project_prefs", MODE_PRIVATE)
                .getString("branch:"+destinationRepo, meta.optString("default_branch","main"));
            if(branch.isEmpty()) branch = "main";
            state.put("branch", branch);
        }
        savePendingUpload(state);

        boolean emptyRepository = state.optBoolean("empty_repository",false);
        String parent = state.optString("parent_sha","");
        String baseTree = state.optString("base_tree_sha","");
        if(parent.isEmpty() && !emptyRepository) {
            try {
                JSONObject head = requestWithRetry("GET",
                    "/repos/"+owner+"/"+repoName+"/git/ref/heads/"+URLEncoder.encode(branch,"UTF-8"),null);
                parent = head.getJSONObject("object").getString("sha");
                JSONObject parentCommit = requestWithRetry("GET",
                    "/repos/"+owner+"/"+repoName+"/git/commits/"+parent,null);
                baseTree = parentCommit.getJSONObject("tree").getString("sha");
                state.put("parent_sha",parent);
                state.put("base_tree_sha",baseTree);
            } catch(IOException headError) {
                String message = headError.getMessage()==null ? "" : headError.getMessage().toLowerCase(Locale.ROOT);
                if(message.contains("404") && meta.optString("default_branch","").isEmpty()) {
                    emptyRepository = true;
                    createReviewRequest = false;
                    state.put("empty_repository",true);
                    state.put("review",false);
                } else {
                    throw headError;
                }
            }
            savePendingUpload(state);
        }

        JSONObject uploaded = state.optJSONObject("uploaded_blobs");
        if(uploaded==null) uploaded = new JSONObject();
        int done = uploaded.length();
        long totalBytes = 0, completedBytes = 0;
        for (UploadFile file : files) totalBytes += file.bytes.length;
        for (UploadFile file : files) {
            if (!uploaded.optString(file.path,"").isEmpty()) completedBytes += file.bytes.length;
        }
        updateUploadProgress(35 + (int)(55.0 * completedBytes / Math.max(1L,totalBytes)),
            "الرفع إلى GitHub: " + done + " من " + files.size() + " ملفات", false);
        for(UploadFile file:files) {
            if(!uploaded.optString(file.path,"").isEmpty()) continue;
            JSONObject created = postBlobWithProgress(owner, repoName, file, completedBytes, totalBytes);
            uploaded.put(file.path,created.getString("sha"));
            state.put("uploaded_blobs",uploaded);
            savePendingUpload(state);
            done++;
            completedBytes += file.bytes.length;
            int percent = 35 + (int)(55.0 * completedBytes / Math.max(1L,totalBytes));
            updateUploadProgress(percent, "تم رفع " + done + " من " + files.size() +
                " ملفات إلى GitHub — " + percent + "%", false);
            final int completedCount = done;
            final int fileCount = files.size();
            handler.post(() -> say("رفع الملفات داخل "+folder+" — "+completedCount+" من "+fileCount+
                "\nتقدم الرفع محفوظ تلقائياً ويمكن استكماله."));
        }

        updateUploadProgress(92, "اكتمل إرسال الملفات — إنشاء سجل التغيير…", false);
        String commitSha = state.optString("commit_sha","");
        if(commitSha.isEmpty()) {
            JSONArray tree = new JSONArray();
            for(UploadFile file:files) {
                JSONObject entry = new JSONObject();
                entry.put("path",file.path);
                entry.put("mode","100644");
                entry.put("type","blob");
                entry.put("sha",uploaded.getString(file.path));
                tree.put(entry);
            }
            JSONObject treeBody = new JSONObject();
            if(!baseTree.isEmpty()) treeBody.put("base_tree",baseTree);
            treeBody.put("tree",tree);
            JSONObject createdTree = requestWithRetry("POST",
                "/repos/"+owner+"/"+repoName+"/git/trees",treeBody);
            String treeSha = createdTree.getString("sha");

            JSONObject commitBody = new JSONObject();
            commitBody.put("message","رفع ملفات إلى "+folder+" عبر رفيقي GitHub");
            commitBody.put("tree",treeSha);
            if(!parent.isEmpty()) commitBody.put("parents",new JSONArray().put(parent));
            JSONObject createdCommit = requestWithRetry("POST",
                "/repos/"+owner+"/"+repoName+"/git/commits",commitBody);
            commitSha = createdCommit.getString("sha");
            state.put("tree_sha",treeSha);
            state.put("commit_sha",commitSha);
            state.put("phase","commit_ready");
            savePendingUpload(state);
        }

        boolean review = state.optBoolean("review",createReviewRequest) && !emptyRepository;
        String targetBranch = state.optString("target_branch","");
        if(targetBranch.isEmpty()) {
            targetBranch = review ? "rafiki/upload-"+state.getString("session_id") : branch;
            state.put("target_branch",targetBranch);
            savePendingUpload(state);
        }

        if(review) {
            ensureUploadBranch(owner,repoName,targetBranch,commitSha);
        } else {
            ensureDirectUploadBranch(owner,repoName,branch,parent,commitSha);
        }
        state.put("phase","branch_ready");
        savePendingUpload(state);
        updateUploadProgress(98, "الملفات وصلت إلى GitHub — إنهاء طلب المراجعة…", false);

        if(review) {
            String pullUrl = state.optString("pull_request_url","");
            if(pullUrl.isEmpty()) {
                pullUrl = findExistingUploadPullRequest(owner,repoName,targetBranch,branch);
                if(pullUrl.isEmpty()) {
                    JSONObject pull = new JSONObject();
                    pull.put("title","رفع ملفات إلى "+folder+" عبر رفيقي");
                    pull.put("head",targetBranch);
                    pull.put("base",branch);
                    pull.put("body","تم رفع الملفات داخل المجلد "+folder+
                        " بواسطة تطبيق رفيقي. راجع التغييرات قبل الدمج.");
                    JSONObject result = requestWithRetry("POST",
                        "/repos/"+owner+"/"+repoName+"/pulls",pull);
                    pullUrl = result.optString("html_url","");
                }
                if(pullUrl.isEmpty()) throw new IOException("تم رفع الفرع لكن لم يرجع GitHub رابط طلب المراجعة.");
                state.put("pull_request_url",pullUrl);
                savePendingUpload(state);
            }
            completePendingUpload(state,
                "اكتمل رفع "+files.size()+" ملفاً داخل "+folder+
                    "، وتم إنشاء طلب مراجعة قبل الدمج.",
                pullUrl);
        } else {
            String url = "https://github.com/"+destinationRepo+"/tree/"+targetBranch+"/"+Uri.encode(folder,"/");
            completePendingUpload(state,
                "اكتمل رفع "+files.size()+" ملفاً داخل المجلد المستقل "+folder+".",
                url);
        }
    }
 
    private ArrayList<UploadFile> prepareStagedUploadFiles(JSONObject state) throws Exception {
        updateUploadProgress(20, "فحص الملفات وتجهيز المحتويات…", true);
        ArrayList<UploadFile> files = new ArrayList<>();
        HashSet<String> usedPaths = new HashSet<>();
        long total = 0;
        JSONArray sources = state.getJSONArray("sources");
        String folder = state.getString("folder");
        File sessionDir = uploadSessionDirectory(state);

        for(int i=0;i<sources.length();i++) {
            JSONObject source = sources.getJSONObject(i);
            File sourceFile = new File(sessionDir,source.getString("local_name"));
            if(!sourceFile.exists())
                throw new IOException("الملف المؤقت مفقود: "+source.optString("name")+". أعد اختياره بعد إلغاء العملية.");
            String originalName = source.optString("name","upload.bin");
            String safeName = safePath(originalName.replace('\\','/'));
            if(safeName.contains("/")) safeName = safeName.substring(safeName.lastIndexOf('/')+1);
            if(safeName.isEmpty()) safeName = "upload.bin";

            if(originalName.toLowerCase(Locale.ROOT).endsWith(".zip") && state.optBoolean("extract_zip",true)) {
                String archiveFolder = safeName.replaceAll("(?i)\\.zip$","")
                    .replaceAll("[^A-Za-z0-9._-]","_");
                if(archiveFolder.isEmpty() || archiveFolder.equalsIgnoreCase(".git")) archiveFolder = "archive";
                try(ZipInputStream zip = new ZipInputStream(new FileInputStream(sourceFile))) {
                    ZipEntry entry;
                    while((entry=zip.getNextEntry())!=null) {
                        if(entry.isDirectory()) continue;
                        String relative = safePath(entry.getName());
                        if(relative.isEmpty()) continue;
                        String targetPath = uniquePath(folder+"/"+archiveFolder+"/"+relative,usedPaths);
                        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                        byte[] buffer = new byte[8192];
                        int n;
                        long lastEntryProgress = 0;
                        while((n=zip.read(buffer))>0) {
                            bytes.write(buffer,0,n);
                            if(bytes.size()-lastEntryProgress>=512L*1024 || bytes.size()==20L*1024*1024) {
                                lastEntryProgress = bytes.size();
                                updateUploadProgress(20, "فحص «"+originalName+"» — "+megabytes(total+bytes.size())+" بعد الفك", true);
                            }
                            if(bytes.size()>20L*1024*1024)
                                throw new IOException("الملف «"+relative+"» داخل ZIP تجاوز 20 MB بعد الفك. يمكنك رفع ZIP كما هو أو تقسيم الأرشيف.");
                        }
                        byte[] content = bytes.toByteArray();
                        total += content.length;
                        files.add(new UploadFile(targetPath,content));
                        if(files.size()>300)
                            throw new IOException("الأرشيف «"+originalName+"» يحتوي على أكثر من 300 ملف بعد فك الضغط. اختر رفع ZIP كما هو أو قسّم الأرشيف.");
                        if(total>70L*1024*1024)
                            throw new IOException("محتويات «"+originalName+"» بعد فك الضغط تجاوزت 70 MB (وصلت إلى "+
                                megabytes(total)+"). حجم ZIP المضغوط هو "+megabytes(sourceFile.length())+
                                ". اختر «رفع ZIP كما هو» أو قسّم محتوياته.");
                    }
                }
            } else {
                byte[] content;
                try(FileInputStream in=new FileInputStream(sourceFile);
                    ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[8192];
                    int n;
                    while((n=in.read(buffer))>0) out.write(buffer,0,n);
                    content = out.toByteArray();
                }
                total += content.length;
                files.add(new UploadFile(uniquePath(folder+"/"+safeName,usedPaths),content));
                if(files.size()>300 || total>70L*1024*1024)
                    throw new IOException("تجاوزت الحزمة الحد: 300 ملف أو 70 MB.");
            }
        }
        updateUploadProgress(35, "اكتمل فحص وتجهيز " + files.size() + " ملفاً — بدء الرفع إلى GitHub", false);
        return files;
    }

    private JSONObject postBlobWithProgress(String owner, String repo, UploadFile file,
                                             long completedBytes, long totalBytes) throws Exception {
        JSONObject blob = new JSONObject();
        blob.put("content", Base64.encodeToString(file.bytes, Base64.NO_WRAP));
        blob.put("encoding", "base64");
        byte[] payload = blob.toString().getBytes(StandardCharsets.UTF_8);
        String path = "/repos/" + owner + "/" + repo + "/git/blobs";
        Exception last = null;

        for (int attempt = 0; attempt < 3; attempt++) {
            HttpURLConnection connection = null;
            try {
                URL url = new URL(API + path);
                connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setConnectTimeout(30000);
                connection.setReadTimeout(60000);
                connection.setUseCaches(false);
                connection.setFixedLengthStreamingMode(payload.length);
                connection.setRequestProperty("User-Agent", "Rafiki-GitHub-Android/1.7.0");
                connection.setRequestProperty("Accept", "application/vnd.github+json");
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                connection.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
                connection.setRequestProperty("Authorization", "Bearer " + token);
                int sent = 0, lastReported = 0;
                try (OutputStream output = connection.getOutputStream()) {
                    while (sent < payload.length) {
                        int count = Math.min(32768, payload.length - sent);
                        output.write(payload, sent, count);
                        sent += count;
                        if (sent - lastReported >= 65536 || sent == payload.length) {
                            lastReported = sent;
                            double fraction = sent / (double)Math.max(1, payload.length);
                            long effective = completedBytes + (long)(file.bytes.length * fraction);
                            int percent = 35 + (int)(55.0 * effective / Math.max(1L, totalBytes));
                            String name = file.path.substring(file.path.lastIndexOf('/') + 1);
                            updateUploadProgress(percent, "جارٍ إرسال " + name + " — " + percent + "%", false);
                        }
                    }
                    output.flush();
                }
                int code = connection.getResponseCode();
                InputStream response = code >= 200 && code < 300
                    ? connection.getInputStream() : connection.getErrorStream();
                StringBuilder bodyText = new StringBuilder();
                if (response != null) {
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(response, StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = reader.readLine()) != null) bodyText.append(line);
                    }
                }
                JSONObject result;
                try { result = new JSONObject(bodyText.toString()); }
                catch (Exception ignored) { result = new JSONObject(); }
                if (code >= 200 && code < 300) return result;
                if (code == 401 && !vault.readRefreshToken().isEmpty() && attempt < 2) {
                    refreshOAuthToken();
                    continue;
                }
                String message = result.optString("message", "GitHub HTTP " + code);
                if (code == 400 || code == 401 || code == 403 || code == 404 || code == 409 || code == 422)
                    throw new IOException(message + " (HTTP " + code + ")");
                throw new IOException(message + " (HTTP " + code + ")");
            } catch (Exception e) {
                last = e;
                String message = e.getMessage() == null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
                boolean permanent = message.contains("http 400") || message.contains("http 401") ||
                    message.contains("http 403") || message.contains("http 404") ||
                    message.contains("http 409") || message.contains("http 422");
                if (permanent || attempt == 2) throw e;
                try { Thread.sleep(900L * (attempt + 1)); }
                catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IOException("توقف إرسال الملف.");
                }
            } finally {
                if (connection != null) connection.disconnect();
            }
        }
        throw last == null ? new IOException("تعذر إرسال الملف إلى GitHub.") : last;
    }

    private JSONObject requestWithRetry(String method, String path, JSONObject body) throws Exception {
        Exception last = null;
        for(int attempt=0;attempt<3;attempt++) {
            try {
                return request(method,path,body);
            } catch(Exception e) {
                last = e;
                String message = e.getMessage()==null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
                boolean permanent = message.contains("http 400") || message.contains("http 401") ||
                    message.contains("http 403") || message.contains("http 404") ||
                    message.contains("http 409") || message.contains("http 422");
                if(permanent || attempt==2) throw e;
                try { Thread.sleep(800L*(attempt+1)); }
                catch(InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IOException("توقفت إعادة المحاولة.");
                }
            }
        }
        throw last==null ? new IOException("تعذر الاتصال بـ GitHub.") : last;
    }

    private JSONObject getBranchRefOrNull(String owner,String repo,String branch) throws Exception {
        try {
            return requestWithRetry("GET","/repos/"+owner+"/"+repo+"/git/ref/heads/"+
                URLEncoder.encode(branch,"UTF-8"),null);
        } catch(IOException e) {
            String message=e.getMessage()==null ? "" : e.getMessage().toLowerCase(Locale.ROOT);
            if(message.contains("http 404") || message.contains("not found")) return null;
            throw e;
        }
    }

    private void ensureUploadBranch(String owner,String repo,String branch,String commitSha) throws Exception {
        JSONObject existing = getBranchRefOrNull(owner,repo,branch);
        if(existing!=null) {
            String currentSha=existing.getJSONObject("object").getString("sha");
            if(!commitSha.equals(currentSha))
                throw new IOException("يوجد فرع بنفس اسم الرفع لكنه يشير إلى تغييرات مختلفة. لن أستبدله حفاظاً على ملفاتك.");
            return;
        }
        JSONObject create = new JSONObject();
        create.put("ref","refs/heads/"+branch);
        create.put("sha",commitSha);
        requestWithRetry("POST","/repos/"+owner+"/"+repo+"/git/refs",create);
    }

    private void ensureDirectUploadBranch(String owner,String repo,String branch,String parentSha,String commitSha) throws Exception {
        JSONObject current = getBranchRefOrNull(owner,repo,branch);
        if(current!=null) {
            String currentSha=current.getJSONObject("object").getString("sha");
            if(commitSha.equals(currentSha)) return;
            if(parentSha.isEmpty() || !parentSha.equals(currentSha))
                throw new IOException("تغير الفرع أثناء توقف الرفع. لم أكتب فوق التعديلات الجديدة؛ راجع الفرع ثم أعد العملية.");
            JSONObject patch = new JSONObject();
            patch.put("sha",commitSha);
            patch.put("force",false);
            requestWithRetry("PATCH","/repos/"+owner+"/"+repo+"/git/refs/heads/"+
                URLEncoder.encode(branch,"UTF-8"),patch);
            return;
        }
        if(!parentSha.isEmpty())
            throw new IOException("فرع العمل لم يعد موجوداً. لن أنشئه تلقائياً حتى لا أغير هيكل المشروع.");
        JSONObject create = new JSONObject();
        create.put("ref","refs/heads/"+branch);
        create.put("sha",commitSha);
        requestWithRetry("POST","/repos/"+owner+"/"+repo+"/git/refs",create);
    }

    private String findExistingUploadPullRequest(String owner,String repo,String headBranch,String baseBranch) throws Exception {
        String head = URLEncoder.encode(owner+":"+headBranch,"UTF-8");
        String base = URLEncoder.encode(baseBranch,"UTF-8");
        JSONArray existing = requestArray("/repos/"+owner+"/"+repo+"/pulls?state=open&head="+head+"&base="+base,token);
        if(existing.length()==0) return "";
        JSONObject first = existing.optJSONObject(0);
        return first==null ? "" : first.optString("html_url","");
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