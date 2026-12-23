package com.textbook.loop.common;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * 轻量 xlsx 读写（不引入 POI）：
 * 读：解析 sharedStrings.xml 与第一张 worksheet 的单元格；写：inlineStr 单元格生成最小 OOXML 包。
 * 仅覆盖教务端「教材—课程绑定」模板与导入所需的表格场景。
 */
public final class XlsxUtil {

    private XlsxUtil() {
    }

    private static final Pattern SI = Pattern.compile("(?s)<si>(.*?)</si>");
    private static final Pattern T = Pattern.compile("(?s)<t[^>]*>(.*?)</t>");
    private static final Pattern ROW = Pattern.compile("(?s)<row[^>]*>(.*?)</row>|<row[^>]*/>");
    private static final Pattern CELL = Pattern.compile("(?s)<c([^>]*?)(?:/>|>(.*?)</c>)");
    private static final Pattern ATTR_REF = Pattern.compile("\\sr=\"([A-Z]+)(\\d+)\"");
    private static final Pattern ATTR_TYPE = Pattern.compile("\\st=\"([^\"]+)\"");
    private static final Pattern V = Pattern.compile("(?s)<v>(.*?)</v>");
    private static final Pattern IS_TEXT = Pattern.compile("(?s)<is>(.*?)</is>");

    public static List<List<String>> read(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw BizException.badRequest("Excel 文件为空");
        }
        Map<String, byte[]> entries = new HashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (!entry.isDirectory()) {
                    entries.put(entry.getName().replace('\\', '/'), zis.readAllBytes());
                }
            }
        } catch (IOException e) {
            throw BizException.badRequest("Excel 文件解析失败，请确认是 .xlsx 格式");
        }
        if (!entries.containsKey("xl/workbook.xml")) {
            throw BizException.badRequest("Excel 文件解析失败，请确认是 .xlsx 格式（不支持旧版 .xls）");
        }
        List<String> shared = new ArrayList<>();
        byte[] sharedBytes = entries.get("xl/sharedStrings.xml");
        if (sharedBytes != null) {
            String xml = new String(sharedBytes, StandardCharsets.UTF_8);
            Matcher m = SI.matcher(xml);
            while (m.find()) {
                StringBuilder sb = new StringBuilder();
                Matcher tm = T.matcher(m.group(1));
                while (tm.find()) {
                    sb.append(decode(tm.group(1)));
                }
                shared.add(sb.toString());
            }
        }
        String sheetName = null;
        for (String name : entries.keySet()) {
            if (name.matches("xl/worksheets/sheet\\d+\\.xml")) {
                if (sheetName == null || name.compareTo(sheetName) < 0) {
                    sheetName = name;
                }
            }
        }
        if (sheetName == null) {
            throw BizException.badRequest("Excel 里没有可读取的工作表");
        }
        String sheetXml = new String(entries.get(sheetName), StandardCharsets.UTF_8);
        Map<Integer, Map<Integer, String>> grid = new LinkedHashMap<>();
        int maxRow = 0;
        int maxCol = 0;
        Matcher rm = ROW.matcher(sheetXml);
        while (rm.find()) {
            String rowXml = rm.group(1);
            if (rowXml == null) {
                continue;
            }
            // 行号从第一个单元格的引用推断；没有单元格的行直接跳过
            Matcher cm = CELL.matcher(rowXml);
            while (cm.find()) {
                String attrs = cm.group(1) == null ? "" : cm.group(1);
                String body = cm.group(2) == null ? "" : cm.group(2);
                Matcher ref = ATTR_REF.matcher(attrs);
                if (!ref.find()) {
                    continue;
                }
                int col = colIndex(ref.group(1));
                int row = Integer.parseInt(ref.group(2));
                String type = "";
                Matcher tm = ATTR_TYPE.matcher(attrs);
                if (tm.find()) {
                    type = tm.group(1);
                }
                String value = "";
                if ("s".equals(type)) {
                    Matcher vm = V.matcher(body);
                    if (vm.find()) {
                        int idx = parseIntSafe(vm.group(1), -1);
                        if (idx >= 0 && idx < shared.size()) {
                            value = shared.get(idx);
                        }
                    }
                } else if ("inlineStr".equals(type)) {
                    StringBuilder sb = new StringBuilder();
                    Matcher im = IS_TEXT.matcher(body);
                    if (im.find()) {
                        Matcher t2 = T.matcher(im.group(1));
                        while (t2.find()) {
                            sb.append(decode(t2.group(1)));
                        }
                    }
                    value = sb.toString();
                } else if ("b".equals(type)) {
                    Matcher vm = V.matcher(body);
                    value = vm.find() ? ("1".equals(vm.group(1)) ? "TRUE" : "FALSE") : "";
                } else {
                    Matcher vm = V.matcher(body);
                    value = vm.find() ? decode(vm.group(1)) : "";
                    value = normalizeNumber(value);
                }
                grid.computeIfAbsent(row, k -> new HashMap<>()).put(col, value);
                maxRow = Math.max(maxRow, row);
                maxCol = Math.max(maxCol, col);
            }
        }
        List<List<String>> rows = new ArrayList<>();
        for (int r = 1; r <= maxRow; r++) {
            Map<Integer, String> cells = grid.get(r);
            List<String> row = new ArrayList<>();
            boolean any = false;
            for (int c = 0; c <= maxCol; c++) {
                String v = cells == null ? "" : cells.getOrDefault(c, "");
                if (v != null && !v.isBlank()) {
                    any = true;
                }
                row.add(v == null ? "" : v.trim());
            }
            if (any) {
                rows.add(row);
            }
        }
        return rows;
    }

    public static byte[] write(String sheetName, List<String> headers, List<List<String>> rows) {
        try {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            try (ZipOutputStream zos = new ZipOutputStream(bos)) {
                put(zos, "[Content_Types].xml",
                        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                                + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                                + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
                                + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
                                + "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>"
                                + "</Types>");
                put(zos, "_rels/.rels",
                        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
                                + "</Relationships>");
                put(zos, "xl/workbook.xml",
                        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                                + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
                                + "<sheets><sheet name=\"" + esc(sheetName == null ? "导入模板" : sheetName) + "\" sheetId=\"1\" r:id=\"rId1\"/></sheets>"
                                + "</workbook>");
                put(zos, "xl/_rels/workbook.xml.rels",
                        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                                + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
                                + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
                                + "</Relationships>");
                put(zos, "xl/styles.xml",
                        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                                + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                                + "<fonts count=\"1\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>"
                                + "<fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills>"
                                + "<borders count=\"1\"><border/></borders><cellStyleXfs count=\"1\"><xf/></cellStyleXfs>"
                                + "<cellXfs count=\"1\"><xf xfId=\"0\"/></cellXfs></styleSheet>");
                StringBuilder sheet = new StringBuilder();
                sheet.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
                        .append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");
                List<List<String>> all = new ArrayList<>();
                if (headers != null) {
                    all.add(headers);
                }
                if (rows != null) {
                    all.addAll(rows);
                }
                for (int i = 0; i < all.size(); i++) {
                    int rowNo = i + 1;
                    sheet.append("<row r=\"").append(rowNo).append("\">");
                    List<String> row = all.get(i);
                    for (int c = 0; c < row.size(); c++) {
                        String v = row.get(c) == null ? "" : row.get(c);
                        sheet.append("<c r=\"").append(colName(c)).append(rowNo)
                                .append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                                .append(esc(v)).append("</t></is></c>");
                    }
                    sheet.append("</row>");
                }
                sheet.append("</sheetData></worksheet>");
                put(zos, "xl/worksheets/sheet1.xml", sheet.toString());
                zos.finish();
            }
            return bos.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("生成 Excel 模板失败", e);
        }
    }

    private static void put(ZipOutputStream zos, String name, String content) throws IOException {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(content.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }

    private static String colName(int index) {
        StringBuilder sb = new StringBuilder();
        int n = index;
        while (n >= 0) {
            sb.insert(0, (char) ('A' + (n % 26)));
            n = n / 26 - 1;
        }
        return sb.toString();
    }

    private static int colIndex(String letters) {
        int n = 0;
        for (char ch : letters.toCharArray()) {
            n = n * 26 + (ch - 'A' + 1);
        }
        return n - 1;
    }

    private static int parseIntSafe(String s, int fallback) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    /** Excel 数值单元格：整数补 .0 去掉；科学计数法还原为完整数字（ISBN 被当数字时的兜底）。 */
    private static String normalizeNumber(String v) {
        if (v == null) {
            return "";
        }
        String s = v.trim();
        if (s.matches("-?\\d+\\.0+")) {
            return s.substring(0, s.indexOf('.'));
        }
        if (s.matches("-?\\d+(\\.\\d+)?[Ee]\\+?\\d+")) {
            try {
                return new BigDecimal(s).toPlainString();
            } catch (Exception ignored) {
                return s;
            }
        }
        return s;
    }

    private static String decode(String s) {
        if (s == null || s.indexOf('&') < 0) {
            return s == null ? "" : s;
        }
        String out = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&apos;", "'");
        Matcher m = Pattern.compile("&#(x?[0-9a-fA-F]+);").matcher(out);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String code = m.group(1);
            try {
                int cp = code.startsWith("x") || code.startsWith("X")
                        ? Integer.parseInt(code.substring(1), 16) : Integer.parseInt(code);
                m.appendReplacement(sb, Matcher.quoteReplacement(new String(Character.toChars(cp))));
            } catch (Exception e) {
                m.appendReplacement(sb, "");
            }
        }
        m.appendTail(sb);
        return sb.toString().replace("&amp;", "&");
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }
}
