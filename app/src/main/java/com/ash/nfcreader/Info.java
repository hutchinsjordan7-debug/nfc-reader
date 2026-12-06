package com.ash.nfcreader;

import android.nfc.NdefMessage;
import android.nfc.NdefRecord;
import android.nfc.Tag;
import android.nfc.tech.*;
import java.nio.charset.Charset;
import java.util.*;

/** Read-only decoding. Uses only data the standard Android API hands over without authentication. */
final class Info {
    static String hex(byte[] b, String sep) {
        if (b == null) return "";
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < b.length; i++) { if (i > 0) s.append(sep); s.append(String.format("%02X", b[i] & 0xff)); }
        return s.toString();
    }
    static byte[] unhex(String t) {
        t = t.replaceAll("(?i)^hex:", "").replaceAll("[^0-9A-Fa-f]", "");
        if (t.length() % 2 != 0 || t.isEmpty()) throw new IllegalArgumentException("Hex needs pairs of digits (like 0A1B).");
        byte[] o = new byte[t.length() / 2];
        for (int i = 0; i < o.length; i++) o[i] = (byte) Integer.parseInt(t.substring(2 * i, 2 * i + 2), 16);
        return o;
    }
    static String shortName(String t) { return t.substring(t.lastIndexOf('.') + 1); }

    static String mfr(int b) {
        switch (b) {
            case 0x01: return "Motorola"; case 0x02: return "STMicroelectronics"; case 0x03: return "Hitachi";
            case 0x04: return "NXP"; case 0x05: return "Infineon"; case 0x06: return "Cylink";
            case 0x07: return "Texas Instruments"; case 0x08: return "Fujitsu"; case 0x09: return "Matsushita";
            case 0x0A: return "NEC"; case 0x0B: return "Oki"; case 0x0C: return "Toshiba";
            case 0x0D: return "Mitsubishi"; case 0x0E: return "Samsung"; case 0x0F: return "Hyundai";
            case 0x10: return "LG"; case 0x16: return "EM Microelectronic"; default: return null;
        }
    }

    /** Short tag summary (type, techs, size, writable). */
    static String basics(Tag tag) {
        StringBuilder s = new StringBuilder();
        List<String> techs = new ArrayList<>();
        for (String t : tag.getTechList()) techs.add(shortName(t));
        s.append("Technologies: ").append(techs).append("\n");
        s.append("UID: ").append(hex(tag.getId(), ":")).append("\n");
        String type = "Unknown";
        Ndef nd = Ndef.get(tag);
        if (nd != null) {
            String nt = nd.getType();
            if (nt.contains("type1")) type = "NFC Forum Type 1";
            else if (nt.contains("type2")) type = "NFC Forum Type 2 (NTAG / Ultralight style)";
            else if (nt.contains("type3")) type = "NFC Forum Type 3 (FeliCa)";
            else if (nt.contains("type4")) type = "NFC Forum Type 4 (smart card style)";
            else if (nt.contains("mifare.classic")) type = "MIFARE Classic with NDEF";
            else type = nt;
            int m = nd.getMaxSize();
            String guess = m == 144 ? " (likely NTAG213)" : m == 504 ? " (likely NTAG215)" : m == 888 ? " (likely NTAG216)" : "";
            s.append("Type: ").append(type).append(guess).append("\n");
            s.append("Capacity: ").append(m).append(" bytes for NDEF\n");
            s.append("Writable: ").append(nd.isWritable() ? "Yes" : "No (locked or read-only)").append("\n");
            s.append("Can be locked: ").append(nd.canMakeReadOnly() ? "Yes" : "No").append("\n");
        } else {
            MifareClassic mc = tag.getTechList().toString().contains("MifareClassic") ? MifareClassic.get(tag) : null;
            if (mc != null) type = "MIFARE Classic " + mc.getSize() + " bytes";
            else if (tag.getTechList().toString().contains("IsoDep")) type = "ISO-DEP smart card";
            else if (tag.getTechList().toString().contains("MifareUltralight")) type = "MIFARE Ultralight";
            else if (!techs.isEmpty()) type = techs.get(0);
            s.append("Type: ").append(type).append("\n");
            if (mc != null) s.append("Size: ").append(mc.getSize()).append(" bytes, ").append(mc.getSectorCount()).append(" sectors\n");
            s.append("NDEF: ").append(NdefFormatable.get(tag) != null ? "Blank (can be formatted)" : "Not an NDEF tag").append("\n");
            s.append("Writable: not checked (no NDEF)\n");
        }
        return s.toString();
    }

    /** The Card details view: only standard-API values. */
    static String card(Tag tag) {
        StringBuilder s = new StringBuilder();
        byte[] id = tag.getId();
        s.append("UID: ").append(hex(id, ":")).append("\n");
        s.append("UID length: ").append(id.length).append(" bytes\n");
        int b0 = id.length > 0 ? id[0] & 0xff : -1;
        String mf = mfr(b0);
        if (id.length >= 7) s.append("UID maker code: 0x").append(String.format("%02X", b0)).append(mf != null ? " = " + mf : " = not a known maker").append("\n");
        else s.append("UID maker code: not reliable for 4-byte UIDs\n");
        boolean random = id.length == 4 && b0 == 0x08;
        s.append("UID starts 0x08 (random): ").append(random ? "Yes" : "No").append("\n");
        String techStr = Arrays.toString(tag.getTechList());
        Integer atqa = null, sak = null;
        NfcA a = techStr.contains("NfcA") ? NfcA.get(tag) : null;
        if (a != null) {
            byte[] q = a.getAtqa();
            atqa = ((q[1] & 0xff) << 8) | (q[0] & 0xff);
            sak = (int) a.getSak() & 0xff;
            s.append("ATQA: ").append(hex(new byte[]{q[1], q[0]}, " ")).append("\n");
            s.append("SAK: ").append(String.format("%02X", sak)).append("\n");
        }
        String typeLine = null;
        MifareClassic mc = techStr.contains("MifareClassic") ? MifareClassic.get(tag) : null;
        MifareUltralight ul = techStr.contains("MifareUltralight") ? MifareUltralight.get(tag) : null;
        if (mc != null) {
            typeLine = "MIFARE Classic, " + mc.getSize() + " bytes, " + mc.getSectorCount() + " sectors, " + mc.getBlockCount() + " blocks";
            s.append("Card type: ").append(typeLine).append("\n");
        }
        if (ul != null) {
            typeLine = ul.getType() == MifareUltralight.TYPE_ULTRALIGHT_C ? "MIFARE Ultralight C" : ul.getType() == MifareUltralight.TYPE_ULTRALIGHT ? "MIFARE Ultralight / NTAG style" : "MIFARE Ultralight (unknown kind)";
            s.append("Card type: ").append(typeLine).append("\n");
        }
        IsoDep iso = techStr.contains("IsoDep") ? IsoDep.get(tag) : null;
        if (iso != null) {
            byte[] hb = iso.getHistoricalBytes(), hl = iso.getHiLayerResponse();
            if (hb != null) s.append("ATS historical bytes: ").append(hex(hb, " ")).append("\n");
            if (hl != null) s.append("Higher layer response: ").append(hex(hl, " ")).append("\n");
            if (hb == null && hl == null) s.append("ATS / historical bytes: not given by this card\n");
            s.append("(Smart card contents are not read.)\n");
        }
        NfcB nb = techStr.contains("NfcB") ? NfcB.get(tag) : null;
        if (nb != null) s.append("NfcB application data: ").append(hex(nb.getApplicationData(), " ")).append("\n");
        NfcF nf = techStr.contains("NfcF") ? NfcF.get(tag) : null;
        if (nf != null) s.append("NfcF system code: ").append(hex(nf.getSystemCode(), " ")).append("\n");
        NfcV nv = techStr.contains("NfcV") ? NfcV.get(tag) : null;
        if (nv != null) s.append("NfcV: DSFID ").append(String.format("%02X", nv.getDsfId() & 0xff)).append("\n");

        // Hints
        List<String> odd = new ArrayList<>();
        boolean allSame = true;
        for (byte x : id) if (x != id[0]) allSame = false;
        if (id.length >= 4 && allSame) odd.add("UID is all the same byte");
        String hx = hex(id, "");
        if (hx.equals("12345678") || hx.equals("01020304") || hx.equals("AABBCCDD") || hx.equals("DEADBEEF") || hx.equals("00000000") || hx.equals("FFFFFFFF"))
            odd.add("UID is a common test/default value");
        if (id.length == 7 || id.length == 10) {
            if (mf == null) odd.add("UID maker code 0x" + String.format("%02X", b0) + " is not a known maker");
            if (b0 == 0x88) odd.add("UID starts 0x88, which is reserved");
        }
        if (id.length == 4 && b0 == 0x88) odd.add("UID starts 0x88, which is reserved");
        if (id.length != 4 && id.length != 7 && id.length != 10) odd.add("UID length " + id.length + " is not 4, 7 or 10");
        if (mc != null && sak != null) {
            int[] ok = {0x08, 0x09, 0x10, 0x11, 0x18, 0x19, 0x28, 0x38, 0x88};
            boolean fit = false; for (int k : ok) if (k == sak) fit = true;
            if (!fit) odd.add("SAK " + String.format("%02X", sak) + " does not match a MIFARE Classic");
        }
        if (ul != null && sak != null && sak != 0x00) odd.add("SAK is not 00, unusual for Ultralight");
        s.append("\nHINT\n");
        if (!odd.isEmpty()) {
            s.append("UID looks unusual, could be a copy:\n");
            for (String o : odd) s.append("- ").append(o).append("\n");
        } else {
            s.append("UID format looks normal for this card type.\n");
            if (random) s.append("Random UID (0x08): scan twice. A real random-ID card gives a different UID each tap.\n");
        }
        s.append("This is a hint, not proof. Copied (\"magic\") cards can look exactly like originals through the phone's standard NFC API, and only the lock maker's own system can truly confirm a card.\n");
        return s.toString();
    }

    // ---- NDEF decoding ----
    static List<String> records(NdefMessage m) {
        List<String> out = new ArrayList<>();
        if (m == null) return out;
        NdefRecord[] rs = m.getRecords();
        for (int i = 0; i < rs.length; i++) out.add("Record " + (i + 1) + ": " + rec(rs[i]));
        return out;
    }
    static String uriLabel(String u) {
        String l = u.toLowerCase(Locale.ROOT);
        if (l.startsWith("tel:")) return "Phone: " + u.substring(4);
        if (l.startsWith("sms:")) return "SMS: " + u.substring(4);
        if (l.startsWith("mailto:")) return "Email: " + u.substring(7);
        if (l.startsWith("geo:")) return "Location: " + u.substring(4);
        if (l.startsWith("http")) return "Link: " + u;
        return "URI: " + u;
    }
    static String rec(NdefRecord r) {
        try {
            byte[] p = r.getPayload();
            switch (r.getTnf()) {
                case NdefRecord.TNF_EMPTY: return "Empty";
                case NdefRecord.TNF_WELL_KNOWN:
                    if (Arrays.equals(r.getType(), NdefRecord.RTD_TEXT)) {
                        int st = p[0] & 0xff, ll = st & 0x3f;
                        Charset cs = Charset.forName((st & 0x80) == 0 ? "UTF-8" : "UTF-16");
                        return "Text (" + new String(p, 1, ll, "US-ASCII") + "): " + new String(p, 1 + ll, p.length - 1 - ll, cs);
                    }
                    if (Arrays.equals(r.getType(), NdefRecord.RTD_URI)) return uriLabel(r.toUri().toString());
                    if (Arrays.equals(r.getType(), NdefRecord.RTD_SMART_POSTER)) {
                        StringBuilder sb = new StringBuilder("Smart poster");
                        for (String x : records(new NdefMessage(p))) sb.append("\n    ").append(x);
                        return sb.toString();
                    }
                    return "Well-known type " + new String(r.getType()) + ": " + hex(p, " ");
                case NdefRecord.TNF_ABSOLUTE_URI: return uriLabel(r.toUri().toString());
                case NdefRecord.TNF_MIME_MEDIA: {
                    String mime = r.toMimeType();
                    if (mime.equals("application/vnd.wfa.wsc")) return wifi(p);
                    if (mime.equals(Crypto.MIME)) return "ENCRYPTED data (" + p.length + " bytes)";
                    if (mime.startsWith("text/")) return (mime.equals("text/vcard") ? "Contact card:\n" : mime + ":\n") + new String(p, "UTF-8");
                    return "Data (" + mime + "), " + p.length + " bytes: " + hex(p, " ");
                }
                case NdefRecord.TNF_EXTERNAL_TYPE: {
                    String t = new String(r.getType());
                    if (t.equals("android.com:pkg")) return "Open app: " + new String(p);
                    return "External (" + t + "): " + hex(p, " ");
                }
                default: return "Unknown record, " + p.length + " bytes: " + hex(p, " ");
            }
        } catch (Exception e) { return "Could not decode this record"; }
    }
    static String wifi(byte[] p) {
        String[] o = {"", "", ""};
        wscWalk(p, 0, p.length, o);
        return "Wi-Fi: network \"" + o[0] + "\", password \"" + o[1] + "\"" + (o[2].isEmpty() ? "" : ", security " + o[2]);
    }
    static void wscWalk(byte[] p, int from, int to, String[] o) {
        int i = from;
        while (i + 4 <= to) {
            int id = ((p[i] & 0xff) << 8) | (p[i + 1] & 0xff), len = ((p[i + 2] & 0xff) << 8) | (p[i + 3] & 0xff);
            int s = i + 4; if (s + len > to) return;
            if (id == 0x100E) wscWalk(p, s, s + len, o);
            else if (id == 0x1045) o[0] = new String(p, s, len, Charset.forName("UTF-8"));
            else if (id == 0x1027) o[1] = new String(p, s, len, Charset.forName("UTF-8"));
            else if (id == 0x1003 && len == 2) { int a = ((p[s] & 0xff) << 8) | (p[s + 1] & 0xff); o[2] = a == 1 ? "open" : a == 0x20 ? "WPA2-PSK" : a == 0x22 ? "WPA/WPA2" : a == 0x02 ? "WPA-PSK" : "0x" + Integer.toHexString(a); }
            i = s + len;
        }
    }
}
