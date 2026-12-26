package com.verlind.devassistant;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Writes a project's tasks to an .xlsx file with a status drop-down. */
public final class ExcelExporter {
    private ExcelExporter() { }

    public static Path export(Connection c, long projectId) throws SQLException, IOException {
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[]{"ID", "Detyra", "Detajet", "Prioriteti", "Statusi"});
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT id, title, description, priority, status FROM tasks WHERE project_id=? ORDER BY id")) {
            ps.setLong(1, projectId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String status = switch (rs.getString("status")) {
                        case "DONE" -> "Done";
                        case "IN_PROGRESS" -> "In Progress";
                        default -> "To-Do";
                    };
                    rows.add(new String[]{String.valueOf(rs.getLong("id")), rs.getString("title"),
                            rs.getString("description"), rs.getString("priority"), status});
                }
            }
        }
        if (rows.size() == 1) throw new IllegalArgumentException("Project has no tasks or does not exist.");

        Path downloads = Path.of(System.getProperty("user.home"), "Downloads");
        Files.createDirectories(downloads);
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path file = downloads.resolve("devassistant-project-" + projectId + "-" + stamp + ".xlsx");
        write(file, rows);
        return file;
    }

    private static void write(Path file, List<String[]> rows) throws IOException {
        String ns = "http://schemas.openxmlformats.org/";
        String type = "application/vnd.openxmlformats-officedocument.spreadsheetml.";
        try (OutputStream out = Files.newOutputStream(file); ZipOutputStream zip = new ZipOutputStream(out)) {
            put(zip, "[Content_Types].xml", "<Types xmlns=\"" + ns + "package/2006/content-types\">"
                    + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                    + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                    + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"" + type + "sheet.main+xml\"/>"
                    + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"" + type + "worksheet+xml\"/>"
                    + "<Override PartName=\"/xl/styles.xml\" ContentType=\"" + type + "styles+xml\"/></Types>");
            put(zip, "_rels/.rels", rels("officeDocument", "xl/workbook.xml"));
            put(zip, "xl/workbook.xml", "<workbook xmlns=\"" + ns + "spreadsheetml/2006/main\" xmlns:r=\""
                    + ns + "officeDocument/2006/relationships\"><sheets>"
                    + "<sheet name=\"Detyrat\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
            put(zip, "xl/_rels/workbook.xml.rels", "<Relationships xmlns=\"" + ns + "package/2006/relationships\">"
                    + rel("rId1", "worksheet", "worksheets/sheet1.xml")
                    + rel("rId2", "styles", "styles.xml") + "</Relationships>");
            // Style 0: wrapped text. Style 1: bold, wrapped header.
            put(zip, "xl/styles.xml", "<styleSheet xmlns=\"" + ns + "spreadsheetml/2006/main\">"
                    + "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Arial\"/></font>"
                    + "<font><b/><sz val=\"11\"/><name val=\"Arial\"/></font></fonts>"
                    + "<fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill>"
                    + "<fill><patternFill patternType=\"gray125\"/></fill></fills>"
                    + "<borders count=\"1\"><border/></borders>"
                    + "<cellStyleXfs count=\"1\"><xf/></cellStyleXfs><cellXfs count=\"2\">"
                    + "<xf applyAlignment=\"1\"><alignment vertical=\"top\" wrapText=\"1\"/></xf>"
                    + "<xf fontId=\"1\" applyFont=\"1\" applyAlignment=\"1\"><alignment vertical=\"top\" wrapText=\"1\"/></xf>"
                    + "</cellXfs></styleSheet>");

            StringBuilder sheet = new StringBuilder("<worksheet xmlns=\"" + ns + "spreadsheetml/2006/main\"><cols>");
            int[] widths = {8, 45, 80, 14, 16};
            for (int i = 0; i < widths.length; i++) {
                sheet.append("<col min=\"").append(i + 1).append("\" max=\"").append(i + 1)
                     .append("\" width=\"").append(widths[i]).append("\" customWidth=\"1\"/>");
            }
            sheet.append("</cols><sheetData>");
            for (int r = 0; r < rows.size(); r++) {
                sheet.append("<row r=\"").append(r + 1).append("\">");
                for (int col = 0; col < 5; col++) {
                    // Inline strings are never evaluated as formulas.
                    sheet.append("<c r=\"").append((char) ('A' + col)).append(r + 1)
                         .append("\" t=\"inlineStr\" s=\"").append(r == 0 ? 1 : 0)
                         .append("\"><is><t xml:space=\"preserve\">").append(escape(rows.get(r)[col]))
                         .append("</t></is></c>");
                }
                sheet.append("</row>");
            }
            sheet.append("</sheetData><dataValidations count=\"1\">")
                 .append("<dataValidation type=\"list\" showErrorMessage=\"1\" sqref=\"E2:E").append(rows.size())
                 .append("\"><formula1>\"To-Do,In Progress,Done\"</formula1></dataValidation>")
                 .append("</dataValidations></worksheet>");
            put(zip, "xl/worksheets/sheet1.xml", sheet.toString());
        }
    }

    private static String rel(String id, String kind, String target) {
        return "<Relationship Id=\"" + id + "\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/"
                + kind + "\" Target=\"" + target + "\"/>";
    }

    private static String rels(String kind, String target) {
        return "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + rel("rId1", kind, target) + "</Relationships>";
    }

    private static void put(ZipOutputStream zip, String name, String xml) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(("<?xml version=\"1.0\" encoding=\"UTF-8\"?>" + xml).getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static String escape(String value) {
        if (value == null) return "";
        return value.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]", "")
                .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
