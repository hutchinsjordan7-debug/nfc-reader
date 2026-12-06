package com.ash.nfcreader;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.*;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.nfc.*;
import android.nfc.tech.*;
import android.os.Bundle;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;
import org.json.*;

public class MainActivity extends Activity {
    static final int BG = 0xFF121820, CARD = 0xFF1C2733, TXT = 0xFFEAF0F5, ACC = 0xFF5FD0B0, WARN = 0xFFFFB86B, ERR = 0xFFFF7B7B, DIM = 0xFF9AA8B5;
    static final String[] TYPES = {"Text", "URL", "Phone number", "SMS", "Email", "Wi-Fi", "Contact card (vCard)", "Location", "Open an app", "Custom (raw)"};
    static final String[][] HINTS = {
        {"Text"}, {"URL (https://...)"}, {"Phone number"}, {"Phone number", "Message"}, {"Email address", "Subject", "Message"},
        {"Network name", "Password (blank = open)"}, {"Full name", "Phone", "Email", "Organization"}, {"Latitude", "Longitude"},
        {"Package name (com.spotify.music)"}, {"MIME type (text/plain)", "Data (text, or hex:0A1B..)"}};
    static final SimpleDateFormat FMT = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);

    NfcAdapter nfc; SharedPreferences prefs;
    LinearLayout root, banner; FrameLayout body; View[] tabs = new View[4]; int curTab = 0;
    TextView bannerText;

    // scan
    TextView scanHead, scanData, scanCard; EditText scanName, scanNote; LinearLayout decBox; EditText decPw;
    boolean showCard = false; Entry cur; byte[] curEncPayload; boolean loading;
    // write
    Spinner typeSp; LinearLayout fieldBox; List<EditText> fields = new ArrayList<>(); int curType = -1;
    CheckBox encCb, bulkCb, lockCb; EditText encPw, encPw2; TextView wStatus; Button armBtn;
    int mode = 0; // 0 none, 1 write, 2 erase
    NdefMessage armedMsg; char[] armedPw; int counter = 0;
    // history
    EditText search; LinearLayout histList; List<Entry> history = new ArrayList<>();
    // file ops
    byte[] pendingOut;

    static class Entry { long id, time; String name = "", note = "", type = "", uid = "", details = "";
        JSONObject j() throws JSONException { return new JSONObject().put("id", id).put("time", time).put("name", name).put("note", note).put("type", type).put("uid", uid).put("details", details); }
        static Entry of(JSONObject o) { Entry e = new Entry(); e.id = o.optLong("id"); e.time = o.optLong("time"); e.name = o.optString("name"); e.note = o.optString("note"); e.type = o.optString("type"); e.uid = o.optString("uid"); e.details = o.optString("details"); return e; } }

    // ---------- helpers ----------
    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
    TextView tv(String s, int size, int color) { TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color); t.setPadding(0, dp(6), 0, dp(6)); return t; }
    Button btn(String s, View.OnClickListener l) {
        Button b = new Button(this); b.setText(s); b.setTextSize(18); b.setAllCaps(false); b.setTextColor(0xFF0B1116);
        GradientDrawable g = new GradientDrawable(); g.setColor(ACC); g.setCornerRadius(dp(12)); b.setBackground(g);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.setMargins(0, dp(6), 0, dp(6)); b.setLayoutParams(p); return b; }
    EditText et(String hint, boolean pw) {
        EditText e = new EditText(this); e.setHint(hint); e.setTextSize(20); e.setTextColor(TXT); e.setHintTextColor(DIM);
        e.setBackgroundColor(CARD); e.setPadding(dp(12), dp(12), dp(12), dp(12));
        if (pw) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.setMargins(0, dp(6), 0, dp(6)); e.setLayoutParams(p); return e; }
    CheckBox cb(String s) { CheckBox c = new CheckBox(this); c.setText(s); c.setTextSize(18); c.setTextColor(TXT); return c; }
    LinearLayout col() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(dp(16), dp(8), dp(16), dp(24)); return l; }
    ScrollView scroll(View v) { ScrollView s = new ScrollView(this); s.setFillViewport(true); s.addView(v); return s; }
    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
    void copy(String s) { ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("NFC", s)); toast("Copied"); }
    void bg(Runnable r) { new Thread(r).start(); }
    String bytesText(byte[] b) { return new String(b, StandardCharsets.UTF_8); }

    // ---------- lifecycle ----------
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        nfc = NfcAdapter.getDefaultAdapter(this);
        prefs = getSharedPreferences("nfc", MODE_PRIVATE);
        loadHistory();
        root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(BG);
        root.setPadding(0, dp(24), 0, 0);
        banner = new LinearLayout(this); banner.setOrientation(LinearLayout.VERTICAL); banner.setBackgroundColor(0xFF3A2A1A); banner.setPadding(dp(16), dp(8), dp(16), dp(8));
        bannerText = tv("", 18, WARN); banner.addView(bannerText);
        banner.addView(btn("Open NFC settings", v -> startActivity(new Intent(Settings.ACTION_NFC_SETTINGS))));
        root.addView(banner);
        LinearLayout bar = new LinearLayout(this); bar.setBackgroundColor(CARD);
        String[] names = {"Scan", "Write", "History", "About"};
        for (int i = 0; i < 4; i++) { final int k = i; TextView t = tv(names[i], 18, TXT); t.setGravity(Gravity.CENTER); t.setPadding(0, dp(14), 0, dp(14));
            t.setOnClickListener(v -> showTab(k)); bar.addView(t, new LinearLayout.LayoutParams(0, -2, 1)); }
        root.addView(bar);
        body = new FrameLayout(this); root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        tabs[0] = buildScan(); tabs[1] = buildWrite(); tabs[2] = buildHistory(); tabs[3] = buildAbout();
        for (View v : tabs) body.addView(v);
        setContentView(root);
        showTab(0);
        if (getIntent() != null) handleIntent(getIntent());
    }
    @Override protected void onResume() {
        super.onResume(); updateBanner();
        if (nfc != null && nfc.isEnabled()) {
            PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, getClass()).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_MUTABLE);
            nfc.enableForegroundDispatch(this, pi, null, null);
        }
    }
    @Override protected void onPause() { super.onPause(); if (nfc != null) try { nfc.disableForegroundDispatch(this); } catch (Exception e) {} }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); handleIntent(i); }
    void updateBanner() {
        if (nfc == null) { banner.setVisibility(View.VISIBLE); bannerText.setText("This phone has no NFC. The app can't scan or write."); banner.getChildAt(1).setVisibility(View.GONE); }
        else if (!nfc.isEnabled()) { banner.setVisibility(View.VISIBLE); bannerText.setText("NFC is off. Turn it on to scan."); banner.getChildAt(1).setVisibility(View.VISIBLE); }
        else banner.setVisibility(View.GONE);
    }
    void showTab(int k) {
        curTab = k; for (int i = 0; i < 4; i++) tabs[i].setVisibility(i == k ? View.VISIBLE : View.GONE);
        if (k == 2) refreshHistory();
    }
    @SuppressWarnings("deprecation")
    void handleIntent(Intent i) {
        Tag tag = i.getParcelableExtra(NfcAdapter.EXTRA_TAG);
        if (tag == null) return;
        if (mode != 0) doWrite(tag);
        else if (curTab == 1) wStatus("Press \"Start writing\" first, then tap the tag.", WARN);
        else { showTab(0); doScan(tag); }
    }

    // ---------- SCAN ----------
    View buildScan() {
        LinearLayout c = col();
        scanHead = tv("Tap a tag or card on the back of the phone.", 24, ACC); c.addView(scanHead);
        scanName = et("Name (what is this?)", false); scanNote = et("Note", false);
        TextWatcher w = new TextWatcher() { public void beforeTextChanged(CharSequence a, int b, int d, int e) {} public void onTextChanged(CharSequence a, int b, int d, int e) {}
            public void afterTextChanged(Editable e) { if (cur != null && !loading) { cur.name = scanName.getText().toString(); cur.note = scanNote.getText().toString(); saveHistory(); } } };
        scanName.addTextChangedListener(w); scanNote.addTextChangedListener(w);
        c.addView(scanName); c.addView(scanNote);
        LinearLayout row = new LinearLayout(this);
        Button a = btn("Tag data", v -> { showCard = false; syncScanView(); }), b = btn("Card details", v -> { showCard = true; syncScanView(); });
        row.addView(a, new LinearLayout.LayoutParams(0, -2, 1)); row.addView(b, new LinearLayout.LayoutParams(0, -2, 1)); c.addView(row);
        scanData = tv("", 20, TXT); scanData.setTextIsSelectable(true); scanCard = tv("", 20, TXT); scanCard.setTextIsSelectable(true);
        c.addView(scanData); c.addView(scanCard);
        decBox = col(); decBox.setPadding(0, 0, 0, 0); decBox.setVisibility(View.GONE);
        decBox.addView(tv("This tag is encrypted.", 20, WARN)); decPw = et("Password", true); decBox.addView(decPw);
        decBox.addView(btn("Decrypt", v -> doDecryptTag())); c.addView(decBox);
        c.addView(btn("Copy", v -> { if (cur != null) copy(fullText(cur, true)); }));
        syncScanView(); return scroll(c);
    }
    void syncScanView() { scanData.setVisibility(showCard ? View.GONE : View.VISIBLE); scanCard.setVisibility(showCard ? View.VISIBLE : View.GONE); }
    String fullText(Entry e, boolean withDetails) {
        return "Name: " + e.name + "\nNote: " + e.note + "\nTime: " + FMT.format(new Date(e.time)) + "\n\n" + e.details; }

    void doScan(Tag tag) {
        loading = true;
        try {
            Ndef nd = Ndef.get(tag);
            NdefMessage m = nd != null ? nd.getCachedNdefMessage() : null;
            String basics = Info.basics(tag), card = Info.card(tag);
            StringBuilder data = new StringBuilder(basics).append("\n");
            curEncPayload = null;
            if (m == null || (m.getRecords().length == 1 && m.getRecords()[0].getTnf() == NdefRecord.TNF_EMPTY)) data.append("No NDEF records on this tag.\n");
            else {
                data.append("NDEF records:\n");
                for (String s : Info.records(m)) data.append("\n").append(s).append("\n");
                for (NdefRecord r : m.getRecords()) if (r.getTnf() == NdefRecord.TNF_MIME_MEDIA && Crypto.MIME.equals(r.toMimeType()) && Crypto.isEnc(r.getPayload())) curEncPayload = r.getPayload();
            }
            Entry e = new Entry(); e.id = System.currentTimeMillis(); e.time = e.id; e.uid = Info.hex(tag.getId(), ":");
            String ty = ""; for (String l : basics.split("\n")) if (l.startsWith("Type: ")) ty = l.substring(6);
            e.type = ty; e.details = data + "\nCARD DETAILS\n" + card;
            cur = e; history.add(0, e); saveHistory();
            scanName.setText(""); scanNote.setText("");
            scanHead.setText("Scanned " + FMT.format(new Date(e.time)).substring(11)); scanData.setText(data.toString()); scanCard.setText(card);
            decBox.setVisibility(curEncPayload != null ? View.VISIBLE : View.GONE); decPw.setText("");
            if (curEncPayload != null) scanHead.setText("Scanned. Data is ENCRYPTED.");
        } catch (Exception ex) { scanHead.setText("Could not read this tag. Hold it still and try again."); }
        loading = false;
    }
    void doDecryptTag() {
        final char[] pw = chars(decPw); if (pw.length == 0) { toast("Type the password."); return; }
        final byte[] enc = curEncPayload; scanHead.setText("Decrypting...");
        bg(() -> { byte[] pt = Crypto.decrypt(enc, pw); Arrays.fill(pw, ' ');
            runOnUiThread(() -> {
                if (pt == null) { scanHead.setText("Wrong password, or the data was changed."); return; }
                try { StringBuilder s = new StringBuilder("DECRYPTED (shown only here, not saved):\n");
                    for (String r : Info.records(new NdefMessage(pt))) s.append("\n").append(r).append("\n");
                    scanHead.setText("Decrypted."); scanData.setText(scanData.getText() + "\n" + s); decPw.setText(""); showCard = false; syncScanView();
                } catch (Exception e) { scanHead.setText("Decrypted, but the contents are not readable."); } }); });
    }
    char[] chars(EditText e) { Editable t = e.getText(); char[] c = new char[t.length()]; t.getChars(0, c.length, c, 0); return c; }

    // ---------- WRITE ----------
    View buildWrite() {
        LinearLayout c = col();
        typeSp = new Spinner(this); typeSp.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, TYPES) {
            public View getView(int p, View v, ViewGroup g) { TextView t = (TextView) super.getView(p, v, g); t.setTextSize(20); t.setTextColor(TXT); return t; }
            public View getDropDownView(int p, View v, ViewGroup g) { TextView t = (TextView) super.getDropDownView(p, v, g); t.setTextSize(20); t.setPadding(dp(16), dp(14), dp(16), dp(14)); return t; } });
        c.addView(tv("What to write", 18, DIM)); c.addView(typeSp);
        fieldBox = new LinearLayout(this); fieldBox.setOrientation(LinearLayout.VERTICAL); c.addView(fieldBox);
        typeSp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> a, View v, int p, long id) { if (p != curType) setType(p, null); }
            public void onNothingSelected(AdapterView<?> a) {} });
        setType(0, null);
        encCb = cb("Encrypt the data (AES-256)"); c.addView(encCb);
        final LinearLayout eb = col(); eb.setPadding(0, 0, 0, 0); eb.setVisibility(View.GONE);
        eb.addView(tv("If you lose the password, the data can't be recovered. Nobody can reset it. Passwords are never saved.", 16, WARN));
        encPw = et("Password (8+ characters)", true); encPw2 = et("Repeat password", true); eb.addView(encPw); eb.addView(encPw2); c.addView(eb);
        encCb.setOnCheckedChangeListener((x, on) -> eb.setVisibility(on ? View.VISIBLE : View.GONE));
        bulkCb = cb("Write the same data to many tags in a row"); c.addView(bulkCb);
        lockCb = cb("Lock tag read-only after writing"); c.addView(lockCb);
        lockCb.setOnCheckedChangeListener((x, on) -> { if (on) new AlertDialog.Builder(this).setTitle("Permanent lock").setMessage("Locking can NEVER be undone. The tag can't be changed or erased again. Lock tags?")
            .setPositiveButton("Yes, lock", null).setNegativeButton("Cancel", (d, w) -> lockCb.setChecked(false)).setOnCancelListener(d -> lockCb.setChecked(false)).show(); });
        armBtn = btn("Start writing", v -> { if (mode == 1) disarm("Stopped."); else arm(); }); c.addView(armBtn);
        c.addView(btn("Erase / format a tag", v -> new AlertDialog.Builder(this).setTitle("Erase a tag").setMessage("This clears the tag's data. Locked tags can't be erased. Then tap the tag.")
            .setPositiveButton("Erase", (d, w) -> { disarm(null); mode = 2; wStatus("Tap the tag to erase.", ACC); updateArm(); }).setNegativeButton("Cancel", null).show()));
        wStatus = tv("", 20, ACC); c.addView(wStatus);
        c.addView(tv("Templates", 18, DIM));
        c.addView(btn("Save as template", v -> saveTemplate()));
        c.addView(btn("Load or delete template", v -> pickTemplate()));
        c.addView(btn("Export templates to file", v -> exportAsk("Templates", templatesJson().getBytes(StandardCharsets.UTF_8), "nfc-templates.json", "application/json")));
        c.addView(btn("Import templates from file", v -> pickFile(3)));
        return scroll(c);
    }
    void setType(int t, String[] vals) {
        curType = t; typeSp.setSelection(t); fieldBox.removeAllViews(); fields.clear();
        for (int i = 0; i < HINTS[t].length; i++) { EditText e = et(HINTS[t][i], false); if (vals != null && i < vals.length) e.setText(vals[i]); fields.add(e); fieldBox.addView(e); }
        if (t == 0 || t == 3 || t == 4 || t == 9) fields.get(fields.size() - 1).setMinLines(2);
    }
    void wStatus(String s, int color) { wStatus.setText(s); wStatus.setTextColor(color); }
    void updateArm() { armBtn.setText(mode == 1 ? "Stop" : "Start writing"); }
    void disarm(String msg) { mode = 0; armedMsg = null; if (armedPw != null) { Arrays.fill(armedPw, ' '); armedPw = null; } updateArm(); if (msg != null) wStatus(msg, DIM); }
    String f(int i) { return i < fields.size() ? fields.get(i).getText().toString().trim() : ""; }

    NdefMessage buildMessage() {
        String a = f(0);
        if (a.isEmpty()) throw new IllegalArgumentException("Fill in the first box.");
        NdefRecord r;
        switch (curType) {
            case 0: r = NdefRecord.createTextRecord(null, a); break;
            case 1: r = NdefRecord.createUri(a.contains(":") ? a : "https://" + a); break;
            case 2: r = NdefRecord.createUri("tel:" + a.replace(" ", "")); break;
            case 3: r = NdefRecord.createUri("sms:" + a.replace(" ", "") + (f(1).isEmpty() ? "" : "?body=" + Uri.encode(f(1)))); break;
            case 4: { String q = ""; if (!f(1).isEmpty()) q += "subject=" + Uri.encode(f(1)); if (!f(2).isEmpty()) q += (q.isEmpty() ? "" : "&") + "body=" + Uri.encode(f(2));
                r = NdefRecord.createUri("mailto:" + a + (q.isEmpty() ? "" : "?" + q)); break; }
            case 5: r = NdefRecord.createMime("application/vnd.wfa.wsc", wifiPayload(a, f(1))); break;
            case 6: { String v = "BEGIN:VCARD\r\nVERSION:3.0\r\nFN:" + a + "\r\n" + (f(1).isEmpty() ? "" : "TEL:" + f(1) + "\r\n") + (f(2).isEmpty() ? "" : "EMAIL:" + f(2) + "\r\n") + (f(3).isEmpty() ? "" : "ORG:" + f(3) + "\r\n") + "END:VCARD\r\n";
                r = NdefRecord.createMime("text/vcard", v.getBytes(StandardCharsets.UTF_8)); break; }
            case 7: try { Double.parseDouble(a); Double.parseDouble(f(1)); } catch (Exception e) { throw new IllegalArgumentException("Latitude and longitude must be numbers."); }
                r = NdefRecord.createUri("geo:" + a + "," + f(1)); break;
            case 8: r = NdefRecord.createApplicationRecord(a); break;
            default: { String d = f(1); if (d.isEmpty()) throw new IllegalArgumentException("Fill in the data box.");
                byte[] pl = d.toLowerCase().startsWith("hex:") ? Info.unhex(d) : d.getBytes(StandardCharsets.UTF_8);
                r = NdefRecord.createMime(a, pl); }
        }
        return new NdefMessage(r);
    }
    byte[] wifiPayload(String ssid, String pw) {
        ByteArrayOutputStream cred = new ByteArrayOutputStream();
        tlv(cred, 0x1026, new byte[]{1}); tlv(cred, 0x1045, ssid.getBytes(StandardCharsets.UTF_8));
        boolean open = pw.isEmpty();
        tlv(cred, 0x1003, new byte[]{0, (byte) (open ? 0x01 : 0x20)}); tlv(cred, 0x100F, new byte[]{0, (byte) (open ? 0x01 : 0x08)});
        tlv(cred, 0x1027, pw.getBytes(StandardCharsets.UTF_8)); tlv(cred, 0x1020, new byte[]{-1, -1, -1, -1, -1, -1});
        ByteArrayOutputStream o = new ByteArrayOutputStream(); tlv(o, 0x100E, cred.toByteArray()); return o.toByteArray();
    }
    void tlv(ByteArrayOutputStream o, int id, byte[] v) { o.write(id >> 8); o.write(id); o.write(v.length >> 8); o.write(v.length); o.write(v, 0, v.length); }

    void arm() {
        try {
            NdefMessage m = buildMessage();
            if (encCb.isChecked()) {
                char[] p = chars(encPw), p2 = chars(encPw2);
                if (p.length < 8) throw new IllegalArgumentException("Password needs 8 or more characters.");
                if (!Arrays.equals(p, p2)) throw new IllegalArgumentException("The two passwords don't match.");
                Arrays.fill(p2, ' '); armedPw = p;
            }
            armedMsg = m; mode = 1; counter = 0; updateArm();
            wStatus((encCb.isChecked() ? "Encrypted. " : "") + "Ready. Tap a tag now.", ACC);
        } catch (IllegalArgumentException e) { wStatus(e.getMessage(), ERR); }
    }
    void doWrite(Tag tag) {
        final int m = mode; final NdefMessage msg = armedMsg; final char[] pw = armedPw; final boolean lock = lockCb.isChecked(), bulk = bulkCb.isChecked();
        wStatus(pw != null && m == 1 ? "Encrypting and writing... keep the tag on the phone." : "Working... keep the tag on the phone.", WARN);
        bg(() -> {
            String err = null, ok = null;
            try {
                NdefMessage out;
                if (m == 2) out = new NdefMessage(new NdefRecord(NdefRecord.TNF_EMPTY, null, null, null));
                else if (pw != null) out = new NdefMessage(NdefRecord.createMime(Crypto.MIME, Crypto.encrypt(msg.toByteArray(), pw)));
                else out = msg;
                ok = writeTag(tag, out, m == 1 && lock, m == 2);
            } catch (Exception e) { err = e.getMessage() == null || e.getMessage().length() > 120 ? "Write failed. Keep the tag still and try again." : e.getMessage(); }
            final String fe = err, fo = ok;
            runOnUiThread(() -> {
                if (fe != null) { wStatus(fe, ERR); return; }
                if (m == 2) { disarm(null); wStatus("Erased. " + fo, ACC); return; }
                counter++;
                if (bulk) wStatus("Tag " + counter + " done. " + fo + "\nTap the next tag, or press Stop.", ACC);
                else { disarm(null); wStatus("Done. " + fo, ACC); }
            });
        });
    }
    String writeTag(Tag tag, NdefMessage msg, boolean lock, boolean erase) throws Exception {
        Ndef n = Ndef.get(tag); String note = "";
        if (n != null) {
            n.connect();
            try {
                if (!n.isWritable()) throw new Exception("This tag is locked. It can't be written.");
                int sz = msg.toByteArray().length;
                if (sz > n.getMaxSize()) throw new Exception("Too big: needs " + sz + " bytes, tag holds " + n.getMaxSize() + ".");
                n.writeNdefMessage(msg);
                if (!erase) { NdefMessage back = n.getNdefMessage();
                    if (back == null || !Arrays.equals(back.toByteArray(), msg.toByteArray())) throw new Exception("Written, but the check did not match. Try again."); note = "Checked OK. "; }
                if (lock) { if (!n.canMakeReadOnly()) note += "This tag can't be locked."; else if (n.makeReadOnly()) note += "Locked for good."; else note += "Lock failed."; }
            } finally { try { n.close(); } catch (Exception e) {} }
            return note;
        }
        NdefFormatable fm = NdefFormatable.get(tag);
        if (fm == null) throw new Exception("This tag type doesn't support NDEF, so it can't be written here.");
        fm.connect();
        try { if (lock) fm.formatReadOnly(msg); else fm.format(msg); } finally { try { fm.close(); } catch (Exception e) {} }
        note = "Formatted and written. ";
        if (!erase) try { Ndef n2 = Ndef.get(tag); n2.connect(); NdefMessage back = n2.getNdefMessage(); n2.close();
            note += back != null && Arrays.equals(back.toByteArray(), msg.toByteArray()) ? "Checked OK. " : "Check did not match. "; } catch (Exception e) { note += "Could not re-check. "; }
        if (lock) note += "Locked for good.";
        return note;
    }

    // templates
    JSONArray templates() { try { return new JSONArray(prefs.getString("templates", "[]")); } catch (Exception e) { return new JSONArray(); } }
    String templatesJson() { return templates().toString(); }
    void saveTemplate() {
        final EditText n = et("Template name", false);
        new AlertDialog.Builder(this).setTitle("Save template").setMessage("Saves the type and boxes. Passwords are never saved.").setView(n).setPositiveButton("Save", (d, w) -> {
            try { JSONArray a = templates(); JSONArray fs = new JSONArray(); for (EditText e : fields) fs.put(e.getText().toString());
                a.put(new JSONObject().put("name", n.getText().toString().trim().isEmpty() ? "Template" : n.getText().toString().trim()).put("type", curType).put("fields", fs));
                prefs.edit().putString("templates", a.toString()).apply(); toast("Saved"); } catch (Exception e) {} }).setNegativeButton("Cancel", null).show();
    }
    void pickTemplate() {
        final JSONArray a = templates(); if (a.length() == 0) { toast("No templates yet."); return; }
        final String[] names = new String[a.length()]; for (int i = 0; i < names.length; i++) names[i] = a.optJSONObject(i).optString("name");
        new AlertDialog.Builder(this).setTitle("Templates").setItems(names, (d, i) -> { JSONObject o = a.optJSONObject(i); JSONArray fs = o.optJSONArray("fields");
            String[] v = new String[fs.length()]; for (int k = 0; k < v.length; k++) v[k] = fs.optString(k); setType(Math.max(0, Math.min(TYPES.length - 1, o.optInt("type"))), v); })
            .setNeutralButton("Delete one", (d, w) -> new AlertDialog.Builder(this).setTitle("Delete which?").setItems(names, (d2, i) -> {
                JSONArray n2 = new JSONArray(); for (int k = 0; k < a.length(); k++) if (k != i) n2.put(a.opt(k)); prefs.edit().putString("templates", n2.toString()).apply(); toast("Deleted"); }).show())
            .setNegativeButton("Close", null).show();
    }

    // ---------- HISTORY ----------
    View buildHistory() {
        LinearLayout c = col();
        search = et("Search history", false); c.addView(search);
        search.addTextChangedListener(new TextWatcher() { public void beforeTextChanged(CharSequence a, int b, int d, int e) {} public void onTextChanged(CharSequence a, int b, int d, int e) {}
            public void afterTextChanged(Editable e) { refreshHistory(); } });
        c.addView(btn("Export as CSV file", v -> exportAsk("History", csv().getBytes(StandardCharsets.UTF_8), "nfc-history.csv", "text/csv")));
        c.addView(btn("Export as text file", v -> exportAsk("History", plain().getBytes(StandardCharsets.UTF_8), "nfc-history.txt", "text/plain")));
        c.addView(btn("Share as text", v -> shareAsk()));
        c.addView(btn("Import history (CSV file)", v -> pickFile(2)));
        c.addView(btn("Delete all history", v -> new AlertDialog.Builder(this).setTitle("Delete all?").setMessage("This removes every saved scan from this phone.")
            .setPositiveButton("Delete all", (d, w) -> { history.clear(); saveHistory(); refreshHistory(); }).setNegativeButton("Cancel", null).show()));
        histList = new LinearLayout(this); histList.setOrientation(LinearLayout.VERTICAL); c.addView(histList);
        return scroll(c);
    }
    void refreshHistory() {
        histList.removeAllViews(); String q = search.getText().toString().toLowerCase(Locale.ROOT).trim(); int n = 0;
        for (final Entry e : history) {
            if (!q.isEmpty() && !(e.name + " " + e.note + " " + e.type + " " + e.uid + " " + e.details).toLowerCase(Locale.ROOT).contains(q)) continue;
            n++;
            TextView t = tv((e.name.isEmpty() ? "(no name)" : e.name) + "\n" + FMT.format(new Date(e.time)) + "\n" + e.type + "\n" + e.uid, 18, TXT);
            t.setBackgroundColor(CARD); t.setPadding(dp(12), dp(10), dp(12), dp(10));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.setMargins(0, dp(6), 0, dp(6)); t.setLayoutParams(p);
            t.setOnClickListener(v -> openEntry(e)); histList.addView(t);
        }
        if (n == 0) histList.addView(tv(history.isEmpty() ? "No scans yet." : "Nothing found.", 18, DIM));
    }
    void openEntry(final Entry e) {
        LinearLayout c = col(); final EditText nm = et("Name", false), nt = et("Note", false); nm.setText(e.name); nt.setText(e.note);
        c.addView(nm); c.addView(nt); TextView d = tv(e.details, 17, TXT); d.setTextIsSelectable(true); c.addView(d);
        new AlertDialog.Builder(this).setView(scroll(c)).setPositiveButton("Save", (x, w) -> { e.name = nm.getText().toString(); e.note = nt.getText().toString(); saveHistory(); refreshHistory(); })
            .setNeutralButton("Copy", (x, w) -> { e.name = nm.getText().toString(); e.note = nt.getText().toString(); saveHistory(); copy(fullText(e, true)); })
            .setNegativeButton("Delete", (x, w) -> { history.remove(e); saveHistory(); refreshHistory(); }).show();
    }
    void loadHistory() { try { JSONArray a = new JSONArray(prefs.getString("history", "[]")); for (int i = 0; i < a.length(); i++) history.add(Entry.of(a.getJSONObject(i))); } catch (Exception e) {} }
    void saveHistory() { try { JSONArray a = new JSONArray(); for (Entry e : history) a.put(e.j()); prefs.edit().putString("history", a.toString()).apply(); } catch (Exception e) {} }
    String q(String s) { return "\"" + s.replace("\"", "\"\"") + "\""; }
    String csv() { StringBuilder s = new StringBuilder("time,name,note,type,uid,details\r\n");
        for (Entry e : history) s.append(q(FMT.format(new Date(e.time)))).append(',').append(q(e.name)).append(',').append(q(e.note)).append(',').append(q(e.type)).append(',').append(q(e.uid)).append(',').append(q(e.details)).append("\r\n"); return s.toString(); }
    String plain() { StringBuilder s = new StringBuilder(); for (Entry e : history) s.append(fullText(e, true)).append("\n==========\n\n"); return s.toString(); }
    void importCsv(String text) {
        List<List<String>> rows = new ArrayList<>(); List<String> row = new ArrayList<>(); StringBuilder f = new StringBuilder(); boolean inq = false;
        for (int i = 0; i < text.length(); i++) { char ch = text.charAt(i);
            if (inq) { if (ch == '"') { if (i + 1 < text.length() && text.charAt(i + 1) == '"') { f.append('"'); i++; } else inq = false; } else f.append(ch); }
            else if (ch == '"') inq = true; else if (ch == ',') { row.add(f.toString()); f.setLength(0); }
            else if (ch == '\n') { row.add(f.toString()); f.setLength(0); rows.add(row); row = new ArrayList<>(); } else if (ch != '\r') f.append(ch); }
        if (f.length() > 0 || !row.isEmpty()) { row.add(f.toString()); rows.add(row); }
        int n = 0; for (int i = 1; i < rows.size(); i++) { List<String> r = rows.get(i); if (r.size() < 6) continue; Entry e = new Entry();
            try { e.time = FMT.parse(r.get(0)).getTime(); } catch (Exception x) { e.time = System.currentTimeMillis(); }
            e.id = e.time + i; e.name = r.get(1); e.note = r.get(2); e.type = r.get(3); e.uid = r.get(4); e.details = r.get(5); history.add(e); n++; }
        Collections.sort(history, (a, b) -> Long.compare(b.time, a.time)); saveHistory(); refreshHistory(); toast("Imported " + n + " scans");
    }
    void importTemplates(String text) {
        try { JSONArray in = new JSONArray(text), a = templates(); for (int i = 0; i < in.length(); i++) a.put(in.getJSONObject(i)); prefs.edit().putString("templates", a.toString()).apply(); toast("Imported " + in.length() + " templates"); }
        catch (Exception e) { toast("That file isn't a templates file."); }
    }

    // ---------- FILES (local only) ----------
    void exportAsk(final String what, final byte[] data, final String fname, final String mime) {
        final EditText pw = et("Password (blank = no encryption)", true);
        new AlertDialog.Builder(this).setTitle("Export " + what).setMessage("To encrypt the file, type a password. A lost password can't be recovered.").setView(pw)
            .setPositiveButton("Choose where to save", (d, w) -> {
                final char[] p = chars(pw);
                bg(() -> { try { byte[] out = p.length == 0 ? data : Crypto.encrypt(data, p); Arrays.fill(p, ' ');
                    final String name = p.length == 0 ? fname : fname + ".enc";
                    runOnUiThread(() -> { pendingOut = out; Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(p.length == 0 ? mime : "application/octet-stream").putExtra(Intent.EXTRA_TITLE, name); startActivityForResult(i, 1); });
                } catch (Exception e) { runOnUiThread(() -> toast("Could not export.")); } }); }).setNegativeButton("Cancel", null).show();
    }
    void shareAsk() {
        final EditText pw = et("Password (blank = plain text)", true);
        new AlertDialog.Builder(this).setTitle("Share as text").setMessage("With a password, the shared text is encrypted (unreadable without it).").setView(pw).setPositiveButton("Share", (d, w) -> {
            final char[] p = chars(pw);
            bg(() -> { try { String t = plain(); if (p.length > 0) t = "NFC Reader encrypted (AKENC1, base64):\n" + android.util.Base64.encodeToString(Crypto.encrypt(t.getBytes(StandardCharsets.UTF_8), p), android.util.Base64.DEFAULT);
                final String fin = t; runOnUiThread(() -> startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, fin), "Share"))); } catch (Exception e) {} }); }).setNegativeButton("Cancel", null).show();
    }
    void pickFile(int code) { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), code); }
    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) { pendingOut = null; return; }
        Uri u = data.getData();
        try {
            if (req == 1) { OutputStream o = getContentResolver().openOutputStream(u); o.write(pendingOut); o.close(); pendingOut = null; toast("Saved"); }
            else { InputStream in = getContentResolver().openInputStream(u); ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int n; while ((n = in.read(buf)) > 0) b.write(buf, 0, n); in.close(); importBytes(req, b.toByteArray()); }
        } catch (Exception e) { toast("Could not use that file."); }
    }
    void importBytes(final int req, final byte[] d) {
        if (!Crypto.isEnc(d)) { deliver(req, d); return; }
        final EditText pw = et("Password", true);
        new AlertDialog.Builder(this).setTitle("Encrypted file").setMessage("Type the password to open it.").setView(pw).setPositiveButton("Open", (x, w) -> {
            final char[] p = chars(pw);
            bg(() -> { byte[] pt = Crypto.decrypt(d, p); Arrays.fill(p, ' '); runOnUiThread(() -> { if (pt == null) toast("Wrong password, or the file was changed."); else deliver(req, pt); }); }); }).setNegativeButton("Cancel", null).show();
    }
    void deliver(int req, byte[] d) { String t = bytesText(d); if (t.startsWith("\uFEFF")) t = t.substring(1); if (req == 2) importCsv(t); else importTemplates(t); }

    // ---------- ABOUT ----------
    View buildAbout() {
        LinearLayout c = col();
        c.addView(tv("NFC Reader v1.0", 24, ACC));
        c.addView(tv("Free. No ads. No account. Works fully offline. This app has no internet permission, and everything stays on this phone.\n\n"
            + "What it does\nReads ordinary NFC tags and cards, writes NDEF tags, keeps a local history, and encrypts or decrypts tag data and files.\n\n"
            + "What it does not do\nIt does not copy, clone, emulate or crack any card. It does not read bank cards, door keys or key fobs beyond what the standard Android NFC API shows without any key. It never writes to secured cards.\n\n"
            + "Card details\nShows only what Android gives freely: UID, UID length, maker code, ATQA, SAK, ATS bytes, card type and size. The hints (\"looks normal\" or \"looks unusual\") are only hints. They are not proof that a card is original or a copy.\n\n"
            + "Locking\nLock read-only is permanent.\n\n"
            + "Encryption format (v1)\nAES-256-GCM. Key from your password with PBKDF2-HMAC-SHA256, 200,000 rounds, random 16-byte salt, random 12-byte nonce. Data layout: the text AKENC1, salt, nonce, then the encrypted data with its 16-byte check tag. On tags it is stored as one record of type application/vnd.ash.nfcenc holding the whole encrypted NDEF message. Passwords are never saved. If you lose a password, the data cannot be recovered. Encrypted data adds about 60 bytes, so use a larger tag such as NTAG215.", 18, TXT));
        return scroll(c);
    }
}
