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
                    rows.add(new String[]{String.valueOf(rows.size()), rs.getString("title"),
                            rs.getString("description"), rs.getString("priority"), status});
                }
            }
        }
        if (rows.size() == 1) throw new IllegalArgumentException("Project has no tasks or does not exist.");

        String title;
        try (PreparedStatement ps = c.prepareStatement("SELECT name FROM projects WHERE id=?")) {
            ps.setLong(1, projectId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                title = rs.getString(1);
            }
        }
        Path downloads = Path.of(System.getProperty("user.home"), "Downloads");
        Files.createDirectories(downloads);
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        Path file = downloads.resolve("devassistant-project-" + projectId + "-" + stamp + ".xlsx");
        write(file, rows, title);
        return file;
    }

    private static void write(Path file, List<String[]> rows, String title) throws IOException {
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
            // Styles: 0 default, 1 blue header, 2 text, 3 centred, 4 shaded text, 5 shaded centred.
            String left = "<alignment vertical=\"center\" wrapText=\"1\"/></xf>";
            String center = "<alignment horizontal=\"center\" vertical=\"center\" wrapText=\"1\"/></xf>";
            String xf = "<xf borderId=\"1\" applyBorder=\"1\" applyAlignment=\"1\" applyFont=\"1\" applyFill=\"1\" ";
            put(zip, "xl/styles.xml", "<styleSheet xmlns=\"" + ns + "spreadsheetml/2006/main\">"
                    + "<fonts count=\"3\"><font><sz val=\"11\"/><name val=\"Arial\"/></font>"
                    + "<font><b/><sz val=\"12\"/><color rgb=\"FFFFFFFF\"/><name val=\"Arial\"/></font>"
                    + "<font><b/><sz val=\"18\"/><color rgb=\"FF1F4E9E\"/><name val=\"Arial\"/></font></fonts>"
                    + "<fills count=\"4\"><fill><patternFill patternType=\"none\"/></fill>"
                    + "<fill><patternFill patternType=\"gray125\"/></fill>" + solid("FF1F4E9E") + solid("FFEAF1FB")
                    + "</fills><borders count=\"2\"><border/><border>" + side("left") + side("right")
                    + side("top") + side("bottom") + "</border></borders>"
                    + "<cellStyleXfs count=\"1\"><xf/></cellStyleXfs><cellXfs count=\"7\"><xf/>"
                    + xf + "fontId=\"1\" fillId=\"2\">" + center
                    + xf + ">" + left + xf + ">" + center
                    + xf + "fillId=\"3\">" + left + xf + "fillId=\"3\">" + center
                    + xf + "fontId=\"2\" fillId=\"3\">" + center
                    + "</cellXfs><dxfs count=\"3\">" + dxf("FFC6EFCE") + dxf("FFFFEB9C") + dxf("FFFCE4D6")
                    + "</dxfs></styleSheet>");

            StringBuilder sheet = new StringBuilder("<worksheet xmlns=\"" + ns + "spreadsheetml/2006/main\">"
                    + "<sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"2\" topLeftCell=\"A3\" "
                    + "state=\"frozen\"/></sheetView></sheetViews><cols>");
            // Each column is as wide as its longest text, up to a limit; longer text wraps.
            int[] max = {8, 40, 70, 14, 16};
            int[] widths = new int[5];
            for (int col = 0; col < 5; col++) {
                int longest = 6;
                for (String[] row : rows) longest = Math.max(longest, row[col] == null ? 0 : row[col].length());
                widths[col] = Math.min(max[col], longest + 4);
            }
            for (int i = 0; i < widths.length; i++) {
                sheet.append("<col min=\"").append(i + 1).append("\" max=\"").append(i + 1)
                     .append("\" width=\"").append(widths[i]).append("\" customWidth=\"1\"/>");
            }
            sheet.append("</cols><sheetData><row r=\"1\" ht=\"36\" customHeight=\"1\">");
            for (int col = 0; col < 5; col++) {
                sheet.append("<c r=\"").append((char) ('A' + col)).append("1\" t=\"inlineStr\" s=\"6\"><is><t>")
                     .append(col == 0 ? escape(title) : "").append("</t></is></c>");
            }
            sheet.append("</row>");
            for (int r = 0; r < rows.size(); r++) {
                int lines = 1;
                for (int col = 0; col < 5; col++) lines = Math.max(lines, lines(rows.get(r)[col], widths[col]));
                sheet.append("<row r=\"").append(r + 2).append("\" ht=\"").append(Math.min(409, lines * 15 + 8))
                     .append("\" customHeight=\"1\">");
                for (int col = 0; col < 5; col++) {
                    // Inline strings are never evaluated as formulas.
                    sheet.append("<c r=\"").append((char) ('A' + col)).append(r + 2)
                         .append("\" t=\"inlineStr\" s=\"").append(style(r, col))
                         .append("\"><is><t xml:space=\"preserve\">").append(escape(rows.get(r)[col]))
                         .append("</t></is></c>");
                }
                sheet.append("</row>");
            }
            sheet.append("</sheetData><autoFilter ref=\"A2:E").append(rows.size() + 1).append("\"/>")
                 .append("<mergeCells count=\"1\"><mergeCell ref=\"A1:E1\"/></mergeCells>")
                 .append("<conditionalFormatting sqref=\"E3:E").append(rows.size() + 1).append("\">");
            String[] states = {"Done", "In Progress", "To-Do"};
            for (int i = 0; i < states.length; i++) {
                sheet.append("<cfRule type=\"cellIs\" operator=\"equal\" dxfId=\"").append(i)
                     .append("\" priority=\"").append(i + 1).append("\"><formula>\"").append(states[i])
                     .append("\"</formula></cfRule>");
            }
            sheet.append("</conditionalFormatting><dataValidations count=\"1\">")
                 .append("<dataValidation type=\"list\" showErrorMessage=\"1\" sqref=\"E3:E").append(rows.size() + 1)
                 .append("\"><formula1>\"To-Do,In Progress,Done\"</formula1></dataValidation>")
                 .append("</dataValidations></worksheet>");
            put(zip, "xl/worksheets/sheet1.xml", sheet.toString());
        }
    }

    private static int style(int row, int col) {
        if (row == 0) return 1;
        boolean centred = col == 0 || col >= 3;
        return (row % 2 == 0 ? 4 : 2) + (centred ? 1 : 0);
    }

    private static int lines(String value, int width) {
        if (value == null) return 1;
        int total = 0;
        for (String part : value.split("\\R", -1)) {
            total += Math.max(1, (int) Math.ceil(part.length() / Math.max(1.0, width - 4)));
        }
        return total;
    }

    private static String solid(String rgb) {
        return "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"" + rgb + "\"/></patternFill></fill>";
    }

    private static String side(String name) {
        return "<" + name + " style=\"thin\"><color rgb=\"FF9DB7DD\"/></" + name + ">";
    }

    private static String dxf(String rgb) {
        return "<dxf><fill><patternFill><bgColor rgb=\"" + rgb + "\"/></patternFill></fill></dxf>";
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
