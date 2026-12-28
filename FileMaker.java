package com.shiv.jarvis;

import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class FileMaker {

    public interface Done {
        void onDone(String msg);
    }

    private static final String SYSTEM =
            "You make files for the user. Reply ONLY with one JSON object, no other text. "
            + "For a spreadsheet use: {\"type\":\"excel\",\"title\":\"short_file_name\","
            + "\"rows\":[[\"Name\",\"Marks\"],[\"Ravi\",80]]}. "
            + "For a document, letter, email or application use: {\"type\":\"word\","
            + "\"title\":\"short_file_name\",\"paragraphs\":[\"first paragraph\",\"second paragraph\"]}. "
            + "Write the content in the same language the user used. "
            + "Put numbers as JSON numbers. The first row of a spreadsheet is the header.";

    public static void make(final Context ctx, final String key, final String command, final Done cb) {
        new Thread(() -> {
            try {
                String json = askAi(key, command);
                JSONObject o = new JSONObject(json);
                String type = o.optString("type", "word");
                String title = safeName(o.optString("title", "jarvis_file"));
                byte[] data;
                String name;
                String mime;
                if (type.equals("excel")) {
                    data = buildXlsx(o.getJSONArray("rows"));
                    name = title + ".xlsx";
                    mime = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
                } else {
                    data = buildDocx(o.getJSONArray("paragraphs"));
                    name = title + ".docx";
                    mime = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
                }
                String where = save(ctx, name, mime, data);
                cb.onDone("FILE READY: " + name + "\n" + where);
            } catch (Throwable t) {
                cb.onDone("FILE ERROR: " + t);
            }
        }).start();
    }

    // ---------- AI call (Groq) ----------
    private static String askAi(String key, String command) throws Exception {
        JSONObject body = new JSONObject();
        body.put("model", "llama-3.3-70b-versatile");
        body.put("temperature", 0.3);
        body.put("response_format", new JSONObject().put("type", "json_object"));
        JSONArray msgs = new JSONArray();
        msgs.put(new JSONObject().put("role", "system").put("content", SYSTEM));
        msgs.put(new JSONObject().put("role", "user").put("content", command));
        body.put("messages", msgs);

        URL url = new URL("https://api.groq.com/openai/v1/chat/completions");
        HttpURLConnection con = (HttpURLConnection) url.openConnection();
        con.setRequestMethod("POST");
        con.setConnectTimeout(20000);
        con.setReadTimeout(60000);
        con.setDoOutput(true);
        con.setRequestProperty("Content-Type", "application/json");
        con.setRequestProperty("Authorization", "Bearer " + key);
        OutputStream os = con.getOutputStream();
        os.write(body.toString().getBytes("UTF-8"));
        os.close();

        int code = con.getResponseCode();
        InputStream is = code >= 400 ? con.getErrorStream() : con.getInputStream();
        String resp = readAll(is);
        if (code >= 400) throw new Exception("AI error " + code + ": " + resp);
        JSONObject r = new JSONObject(resp);
        return r.getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content");
    }

    private static String readAll(InputStream is) throws Exception {
        if (is == null) return "";
        BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line).append('\n');
        br.close();
        return sb.toString();
    }

    // ---------- Excel (.xlsx) ----------
    private static byte[] buildXlsx(JSONArray rows) throws Exception {
        StringBuilder sd = new StringBuilder();
        for (int i = 0; i < rows.length(); i++) {
            JSONArray r = rows.optJSONArray(i);
            if (r == null) continue;
            sd.append("<row r='").append(i + 1).append("'>");
            for (int j = 0; j < r.length(); j++) {
                Object val = r.get(j);
                String ref = col(j) + (i + 1);
                if (val instanceof Number) {
                    sd.append("<c r='").append(ref).append("'><v>").append(val.toString()).append("</v></c>");
                } else if (val != null && val != JSONObject.NULL) {
                    sd.append("<c r='").append(ref).append("' t='inlineStr'><is><t xml:space='preserve'>")
                            .append(esc(String.valueOf(val))).append("</t></is></c>");
                }
            }
            sd.append("</row>");
        }
        String head = "<?xml version='1.0' encoding='UTF-8' standalone='yes'?>";
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        ZipOutputStream z = new ZipOutputStream(bo);
        put(z, "[Content_Types].xml", head
                + "<Types xmlns='http://schemas.openxmlformats.org/package/2006/content-types'>"
                + "<Default Extension='rels' ContentType='application/vnd.openxmlformats-package.relationships+xml'/>"
                + "<Default Extension='xml' ContentType='application/xml'/>"
                + "<Override PartName='/xl/workbook.xml' ContentType='application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml'/>"
                + "<Override PartName='/xl/worksheets/sheet1.xml' ContentType='application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml'/>"
                + "</Types>");
        put(z, "_rels/.rels", head
                + "<Relationships xmlns='http://schemas.openxmlformats.org/package/2006/relationships'>"
                + "<Relationship Id='rId1' Type='http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument' Target='xl/workbook.xml'/>"
                + "</Relationships>");
        put(z, "xl/workbook.xml", head
                + "<workbook xmlns='http://schemas.openxmlformats.org/spreadsheetml/2006/main' xmlns:r='http://schemas.openxmlformats.org/officeDocument/2006/relationships'>"
                + "<sheets><sheet name='Sheet1' sheetId='1' r:id='rId1'/></sheets></workbook>");
        put(z, "xl/_rels/workbook.xml.rels", head
                + "<Relationships xmlns='http://schemas.openxmlformats.org/package/2006/relationships'>"
                + "<Relationship Id='rId1' Type='http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet' Target='worksheets/sheet1.xml'/>"
                + "</Relationships>");
        put(z, "xl/worksheets/sheet1.xml", head
                + "<worksheet xmlns='http://schemas.openxmlformats.org/spreadsheetml/2006/main'><sheetData>"
                + sd + "</sheetData></worksheet>");
        z.close();
        return bo.toByteArray();
    }

    // ---------- Word (.docx) ----------
    private static byte[] buildDocx(JSONArray paras) throws Exception {
        StringBuilder body = new StringBuilder();
        for (int i = 0; i < paras.length(); i++) {
            body.append("<w:p><w:r><w:t xml:space='preserve'>")
                    .append(esc(paras.optString(i, ""))).append("</w:t></w:r></w:p>");
        }
        String head = "<?xml version='1.0' encoding='UTF-8' standalone='yes'?>";
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        ZipOutputStream z = new ZipOutputStream(bo);
        put(z, "[Content_Types].xml", head
                + "<Types xmlns='http://schemas.openxmlformats.org/package/2006/content-types'>"
                + "<Default Extension='rels' ContentType='application/vnd.openxmlformats-package.relationships+xml'/>"
                + "<Default Extension='xml' ContentType='application/xml'/>"
                + "<Override PartName='/word/document.xml' ContentType='application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml'/>"
                + "</Types>");
        put(z, "_rels/.rels", head
                + "<Relationships xmlns='http://schemas.openxmlformats.org/package/2006/relationships'>"
                + "<Relationship Id='rId1' Type='http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument' Target='word/document.xml'/>"
                + "</Relationships>");
        put(z, "word/document.xml", head
                + "<w:document xmlns:w='http://schemas.openxmlformats.org/wordprocessingml/2006/main'><w:body>"
                + body + "</w:body></w:document>");
        z.close();
        return bo.toByteArray();
    }

    // ---------- helpers ----------
    private static void put(ZipOutputStream z, String name, String content) throws Exception {
        z.putNextEntry(new ZipEntry(name));
        z.write(content.getBytes("UTF-8"));
        z.closeEntry();
    }

    private static String col(int j) {
        String s = "";
        int n = j + 1;
        while (n > 0) {
            int m = (n - 1) % 26;
            s = (char) ('A' + m) + s;
            n = (n - 1) / 26;
        }
        return s;
    }

    private static String esc(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '&') sb.append("&amp;");
            else if (c == '<') sb.append("&lt;");
            else if (c == '>') sb.append("&gt;");
            else if (c == '\'') sb.append("&apos;");
            else if (c == '"') sb.append("&quot;");
            else if (c < 0x20 && c != '\n' && c != '\t') continue;
            else sb.append(c);
        }
        return sb.toString();
    }

    private static String safeName(String s) {
        String n = s.replaceAll("[^A-Za-z0-9_-]", "_");
        if (n.length() > 40) n = n.substring(0, 40);
        if (n.replace("_", "").isEmpty()) n = "jarvis_file";
        return n;
    }

    private static String save(Context ctx, String name, String mime, byte[] data) throws Exception {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
            Uri uri = ctx.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) throw new Exception("file save nahi hui");
            OutputStream os = ctx.getContentResolver().openOutputStream(uri);
            os.write(data);
            os.close();
            return "Downloads folder me dekho.";
        } else {
            File dir = ctx.getExternalFilesDir(null);
            File f = new File(dir, name);
            FileOutputStream fo = new FileOutputStream(f);
            fo.write(data);
            fo.close();
            return f.getAbsolutePath();
        }
    }
}
