package com.rafiki.githubmanager;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public final class TokenVault {
    private static final String PREF = "secure_session";
    private static final String ALIAS = "rafiki_github_token_v1";
    private final Context context;

    public TokenVault(Context c) { context = c.getApplicationContext(); }

    private SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) return ((KeyStore.SecretKeyEntry)ks.getEntry(ALIAS, null)).getSecretKey();
        KeyGenerator kg = KeyGenerator.getInstance("AES", "AndroidKeyStore");
        kg.init(new android.security.keystore.KeyGenParameterSpec.Builder(
            ALIAS, android.security.keystore.KeyProperties.PURPOSE_ENCRYPT |
            android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build());
        return kg.generateKey();
    }

    public void save(String token) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key());
        byte[] encrypted = c.doFinal(token.getBytes(StandardCharsets.UTF_8));
        byte[] iv = c.getIV();
        byte[] all = new byte[iv.length + encrypted.length];
        System.arraycopy(iv, 0, all, 0, iv.length);
        System.arraycopy(encrypted, 0, all, iv.length, encrypted.length);
        prefs().edit().putString("token", Base64.encodeToString(all, Base64.NO_WRAP)).apply();
    }

    public String read() {
        try {
            String value = prefs().getString("token", null);
            if (value == null) return "";
            byte[] all = Base64.decode(value, Base64.NO_WRAP);
            byte[] iv = new byte[12];
            System.arraycopy(all, 0, iv, 0, 12);
            byte[] data = new byte[all.length - 12];
            System.arraycopy(all, 12, data, 0, data.length);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            return new String(c.doFinal(data), StandardCharsets.UTF_8);
        } catch (Exception e) { return ""; }
    }

    public void saveRefreshToken(String value) throws Exception {
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());
        byte[] encrypted=c.doFinal(value.getBytes(StandardCharsets.UTF_8));byte[] iv=c.getIV();
        byte[] all=new byte[iv.length+encrypted.length];System.arraycopy(iv,0,all,0,iv.length);System.arraycopy(encrypted,0,all,iv.length,encrypted.length);
        prefs().edit().putString("oauth_refresh_token",Base64.encodeToString(all,Base64.NO_WRAP)).apply();
    }
    public String readRefreshToken() {
        try {
            String value=prefs().getString("oauth_refresh_token",null);if(value==null)return "";
            byte[] all=Base64.decode(value,Base64.NO_WRAP);byte[] iv=new byte[12];System.arraycopy(all,0,iv,0,12);
            byte[] data=new byte[all.length-12];System.arraycopy(all,12,data,0,data.length);
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,iv));
            return new String(c.doFinal(data),StandardCharsets.UTF_8);
        } catch(Exception e){return "";}
    }
    public void saveExpiresAt(long value){prefs().edit().putLong("oauth_expires_at",value).apply();}
    public long readExpiresAt(){return prefs().getLong("oauth_expires_at",0L);}
    public void clearRefreshToken(){prefs().edit().remove("oauth_refresh_token").remove("oauth_expires_at").apply();}
    public void saveClientId(String value) { prefs().edit().putString("oauth_client_id", value).apply(); }
    public String readClientId() { return prefs().getString("oauth_client_id", ""); }

    public void saveClientSecret(String value) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key());
        byte[] encrypted=c.doFinal(value.getBytes(StandardCharsets.UTF_8)); byte[] iv=c.getIV();
        byte[] all=new byte[iv.length+encrypted.length];System.arraycopy(iv,0,all,0,iv.length);System.arraycopy(encrypted,0,all,iv.length,encrypted.length);
        prefs().edit().putString("oauth_client_secret",Base64.encodeToString(all,Base64.NO_WRAP)).apply();
    }
    public String readClientSecret() {
        try {
            String value=prefs().getString("oauth_client_secret",null);if(value==null)return "";
            byte[] all=Base64.decode(value,Base64.NO_WRAP);byte[] iv=new byte[12];System.arraycopy(all,0,iv,0,12);
            byte[] data=new byte[all.length-12];System.arraycopy(all,12,data,0,data.length);
            Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,iv));
            return new String(c.doFinal(data),StandardCharsets.UTF_8);
        } catch(Exception e){return "";}
    }
    public void saveSelectedRepo(String value) { prefs().edit().putString("selected_repo", value).apply(); }
    public String readSelectedRepo() { return prefs().getString("selected_repo", ""); }

    public void clear() { prefs().edit().remove("token").remove("selected_repo").remove("oauth_refresh_token").remove("oauth_expires_at").apply(); }
    private SharedPreferences prefs() { return context.getSharedPreferences(PREF, Context.MODE_PRIVATE); }
}
