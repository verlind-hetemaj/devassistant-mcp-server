package com.verlind.devassistant;
import com.verlind.devassistant.document.DocumentService;
import com.verlind.devassistant.filesystem.PathGuard;
import com.verlind.devassistant.scanner.ImageService;
import com.verlind.devassistant.scanner.ProjectScanner;
import com.verlind.devassistant.scanner.ProjectStructure;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.StdioServerTransportProvider;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.ServerCapabilities;
import io.modelcontextprotocol.spec.McpSchema.Tool;


import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

/** MCP server exposing project and task-management tools to Claude Desktop. */
public final class DevAssistantMcpServer {
    private DevAssistantMcpServer() { }

    public static void main(String[] args) throws Exception {
        System.setProperty("h2.bindAddress", "127.0.0.1");
        Database.initialize();
        StdioServerTransportProvider transport =
                new StdioServerTransportProvider(McpJsonDefaults.getMapper());

        McpSyncServer server = McpServer.sync(transport)
                .serverInfo("devassistant-mcp-server", "1.0.0")
                .capabilities(ServerCapabilities.builder().tools(true).build())
                .toolCall(tool("create_project", "Create a project in the local DevAssistant database.",
                        schema(Map.of("name", stringField("Project name"),
                                      "description", stringField("Project description")), "name")),
                        (exchange, request) -> createProject(request.arguments()))
                .toolCall(tool("list_projects", "List all projects stored in DevAssistant.", emptySchema()),
                        (exchange, request) -> listProjects())
                .toolCall(tool("create_task", "Create a task under an existing project.",
                        schema(Map.of("project_id", integerField("ID of the project"),
                                      "title", stringField("Task title"),
                                      "description", stringField("Task description"),
                                      "priority", enumField("LOW", "MEDIUM", "HIGH")),
                                "project_id", "title")),
                        (exchange, request) -> createTask(request.arguments()))
                .toolCall(tool("list_tasks", "List tasks. Optionally filter by project ID and status.",
                        schema(Map.of("project_id", integerField("Optional project ID"),
                                      "status", enumField("TODO", "IN_PROGRESS", "DONE")), new String[0])),
                        (exchange, request) -> listTasks(request.arguments()))
                .toolCall(tool("update_task_status", "Change a task status to TODO, IN_PROGRESS, or DONE.",
                        schema(Map.of("task_id", integerField("Task ID"),
                                      "status", enumField("TODO", "IN_PROGRESS", "DONE")),
                                "task_id", "status")),
                        (exchange, request) -> updateTaskStatus(request.arguments()))
                .toolCall(tool("project_summary", "Return task counts grouped by status for a project.",
                        schema(Map.of("project_id", integerField("Project ID")), "project_id")),
                        (exchange, request) -> projectSummary(request.arguments()))
                .toolCall(tool("export_tasks_to_excel", "Export a project's tasks to an Excel file with a status drop-down.",
                        schema(Map.of("project_id", integerField("Project ID")), "project_id")),
                        (exchange, request) -> exportTasksToExcel(request.arguments()))
                .toolCall(tool("scan_project", "Scan an allowed project directory and return file statistics and languages. "
                                + "Set read_images to also get the text inside its images (local OCR).",
                        schema(Map.of("path", stringField("Absolute path of the project directory"),
                                "read_images", Map.of("type", "boolean", "description", "Also OCR the images"),
                                "image_skip", integerField("Images to skip")), "path")),
                        (exchange, request) -> scanProject(request.arguments()))
                .toolCall(tool("read_image", "Get the size, text and a short description of one image, using local tools.",
                                schema(Map.of("path", stringField("Full image path")), "path")),
                        (exchange, request) -> document(() -> ImageService.read(
                                requiredString(request.arguments(), "path"),
                                PathGuard.fromConfig(System.getenv("DEVASSISTANT_ALLOWED_ROOTS")))))
                .toolCall(tool("get_project_structure", "Return the folder and file tree of an allowed project directory.",
                                schema(Map.of("path", stringField("Absolute path of the project directory")), "path")),
                        (exchange, request) -> getProjectStructure(request.arguments()))
                .toolCall(tool("get_document_outline", "Size and numbered sections of a PDF, Office or text file.",
                                schema(Map.of("path", stringField("Full file path"),
                                        "start", integerField("First section")), "path")),
                        (exchange, request) -> document(() -> DocumentService.outline(
                                requiredString(request.arguments(), "path"), number(request.arguments(), "start", 1))))
                .toolCall(tool("search_document", "Keyword search inside a document.",
                                schema(Map.of("path", stringField("Full file path"), "query", stringField("Word or phrase"),
                                        "skip", integerField("Matches to skip")), "path", "query")),
                        (exchange, request) -> document(() -> DocumentService.search(
                                requiredString(request.arguments(), "path"), requiredString(request.arguments(), "query"),
                                number(request.arguments(), "skip", 0))))
                .toolCall(tool("read_document_section", "Read one page, slide, sheet or section.",
                                schema(Map.of("path", stringField("Full file path"), "section", integerField("Section number"),
                                        "offset", integerField("Continue from character")), "path", "section")),
                        (exchange, request) -> document(() -> DocumentService.section(
                                requiredString(request.arguments(), "path"), number(request.arguments(), "section", 1),
                                number(request.arguments(), "offset", 0))))
                .toolCall(tool("read_excel_range", "Read a cell range from an Excel sheet.",
                                schema(Map.of("path", stringField("Full file path"), "sheet", stringField("Sheet name"),
                                        "range", stringField("For example A1:D20")), "path", "sheet", "range")),
                        (exchange, request) -> document(() -> DocumentService.excelRange(
                                requiredString(request.arguments(), "path"), requiredString(request.arguments(), "sheet"),
                                requiredString(request.arguments(), "range"))))
                .build();

        // Keep a reference for the lifetime of the process. STDIO is the MCP protocol channel.
        Runtime.getRuntime().addShutdownHook(new Thread(server::close));
        System.err.println("DevAssistant MCP Server started (STDIO).");
    }

    private static Tool tool(String name, String description, Map<String, Object> inputSchema) {
        return Tool.builder(name, inputSchema).description(description).build();
    }

    private static Map<String, Object> emptySchema() {
        return Map.of("type", "object", "properties", Map.of());
    }

    private static Map<String, Object> schema(Map<String, Object> properties, String... required) {
        Map<String, Object> result = new java.util.HashMap<>();
        result.put("type", "object");
        result.put("properties", properties);
        if (required.length > 0) result.put("required", List.of(required));
        result.put("additionalProperties", false);
        return Map.copyOf(result);
    }

    private static Map<String, Object> stringField(String description) {
        return Map.of("type", "string", "description", description);
    }

    private static Map<String, Object> integerField(String description) {
        return Map.of("type", "integer", "description", description);
    }

    private static Map<String, Object> enumField(String... values) {
        return Map.of("type", "string", "enum", List.of(values));
    }

    private static CallToolResult text(String value) {
        return CallToolResult.builder().content(List.of(new McpSchema.TextContent(value))).build();
    }

    private static CallToolResult error(String value) {
        return CallToolResult.builder().content(List.of(new McpSchema.TextContent(value))).isError(true).build();
    }

    private static String requiredString(Map<String, Object> args, String key) {
        Object value = args.get(key);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalArgumentException("'" + key + "' must be a non-empty string.");
        }
        return text.trim();
    }

    private static long requiredLong(Map<String, Object> args, String key) {
        Object value = args.get(key);

        if (!(value instanceof Number number)) {
            throw new IllegalArgumentException(
                    "'" + key + "' must be a positive integer."
            );
        }

        try {
            long result = new java.math.BigDecimal(number.toString())
                    .longValueExact();

            if (result <= 0) {
                throw new IllegalArgumentException(
                        "'" + key + "' must be a positive integer."
                );
            }

            return result;

        } catch (NumberFormatException | ArithmeticException e) {
            throw new IllegalArgumentException(
                    "'" + key + "' must be a valid positive integer."
            );
        }
    }

    private static CallToolResult createProject(Map<String, Object> args) {
        try (Connection c = Database.connect();
             PreparedStatement ps = c.prepareStatement(
                     "INSERT INTO projects(name, description) VALUES (?, ?)",
                     PreparedStatement.RETURN_GENERATED_KEYS)) {
            String name = requiredString(args, "name");
            String description = optionalString(args, "description");
            ps.setString(1, name);
            ps.setString(2, description);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) return text("Project created successfully. ID: " + keys.getLong(1) + ", name: " + name);
            }
            return text("Project created successfully: " + name);
        } catch (IllegalArgumentException e) {
            return error(e.getMessage());
        } catch (SQLException e) {
            System.err.println("Database error while creating project: " + e.getMessage());
            return error("Could not create project. Please check the input and try again.");
        }
    }

    private static CallToolResult listProjects() {
        StringBuilder out = new StringBuilder("Projects:\n");
        try (Connection c = Database.connect();
             PreparedStatement ps = c.prepareStatement("SELECT id, name, description, created_at FROM projects ORDER BY id");
             ResultSet rs = ps.executeQuery()) {
            boolean found = false;
            while (rs.next()) {
                found = true;
                out.append("- #").append(rs.getLong("id")).append(" ").append(rs.getString("name"))
                   .append(" | ").append(nullSafe(rs.getString("description"))).append("\n");
            }
            return text(found ? out.toString() : "No projects yet. Use create_project to add one.");
        } catch (SQLException e) {
            System.err.println("Database error while listing projects: " + e.getMessage());
            return error("Could not list projects. Please try again.");
        }
    }

    private static CallToolResult createTask(Map<String, Object> args) {
        try (Connection c = Database.connect()) {
            long projectId = requiredLong(args, "project_id");
            if (!projectExists(c, projectId)) return error("Project " + projectId + " does not exist.");
            String title = requiredString(args, "title");
            String description = optionalString(args, "description");
            String priority = optionalString(args, "priority");
            if (priority == null || priority.isBlank()) priority = "MEDIUM";
            priority = priority.toUpperCase();
            if (!List.of("LOW", "MEDIUM", "HIGH").contains(priority)) return error("Priority must be LOW, MEDIUM, or HIGH.");
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO tasks(project_id, title, description, priority) VALUES (?, ?, ?, ?)",
                    PreparedStatement.RETURN_GENERATED_KEYS)) {
                ps.setLong(1, projectId);
                ps.setString(2, title);
                ps.setString(3, description);
                ps.setString(4, priority);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (keys.next()) return text("Task created. ID: " + keys.getLong(1) + ", title: " + title);
                }
            }
            return text("Task created: " + title);
        } catch (IllegalArgumentException e) {
            return error(e.getMessage());
        } catch (SQLException e) {
            System.err.println("Database error while creating task: " + e.getMessage());
            return error("Could not create the task. Please try again.");
        }
    }

    private static CallToolResult listTasks(Map<String, Object> args) {
        StringBuilder sql = new StringBuilder("SELECT t.id, t.title, t.status, t.priority, p.name AS project_name " +
                "FROM tasks t JOIN projects p ON p.id=t.project_id WHERE 1=1");
        Object projectId = args.get("project_id");
        Object status = args.get("status");
        Long validatedProjectId = null;
        String validatedStatus = null;
        if (projectId != null) {
            try {
                validatedProjectId = requiredLong(args, "project_id");
            } catch (IllegalArgumentException e) {
                return error(e.getMessage());
            }
        }
        if (status != null) {
            if (!(status instanceof String value)) {
                return error("Status must be a string.");
            }

            validatedStatus = value.trim().toUpperCase();

            if (!List.of("TODO", "IN_PROGRESS", "DONE")
                    .contains(validatedStatus)) {
                return error("Invalid task status.");
            }
        }
        if (validatedProjectId != null) {
            sql.append(" AND t.project_id=?");
        }
        if (validatedStatus != null) {
            sql.append(" AND t.status=?");
        }
        sql.append(" ORDER BY t.created_at DESC, t.id DESC");
        try (Connection c = Database.connect();
             PreparedStatement ps = c.prepareStatement(sql.toString())) {
            int index = 1;
            if (validatedProjectId != null) {
                ps.setLong(index++, validatedProjectId);
            }
            if (validatedStatus != null) {
                ps.setString(index, validatedStatus);
            }
            try (ResultSet rs = ps.executeQuery()) {
                StringBuilder out = new StringBuilder("Tasks:\n");
                boolean found = false;
                while (rs.next()) {
                    found = true;
                    out.append("- #").append(rs.getLong("id")).append(" [").append(rs.getString("status"))
                       .append("] [").append(rs.getString("priority")).append("] ")
                       .append(rs.getString("title")).append(" (project: ").append(rs.getString("project_name")).append(")\n");
                }
                return text(found ? out.toString() : "No tasks matched the filters.");
            }
        } catch (SQLException e) {
            System.err.println("Database error while listing tasks: " + e.getMessage());
            return error("Could not list tasks. Please try again.");
        }
    }

    private static CallToolResult updateTaskStatus(Map<String, Object> args) {
        try (Connection c = Database.connect(); PreparedStatement ps = c.prepareStatement(
                "UPDATE tasks SET status=? WHERE id=?")) {
            String status = requiredString(args, "status").toUpperCase();
            if (!List.of("TODO", "IN_PROGRESS", "DONE").contains(status)) {
                return error("Status must be TODO, IN_PROGRESS, or DONE.");
            }
            ps.setString(1, status);
            ps.setLong(2, requiredLong(args, "task_id"));
            int changed = ps.executeUpdate();
            return changed == 1 ? text("Task status updated to " + status + ".") : error("Task not found.");
        } catch (IllegalArgumentException e) {
            return error(e.getMessage());
        } catch (SQLException e) {
            System.err.println("Database error while updating task status: " + e.getMessage());
            return error("Could not update the task status. Please try again.");
        }
    }

    private static CallToolResult projectSummary(Map<String, Object> args) {
        try (Connection c = Database.connect()) {
            long projectId = requiredLong(args, "project_id");
            try (PreparedStatement project = c.prepareStatement("SELECT name FROM projects WHERE id=?")) {
                project.setLong(1, projectId);
                try (ResultSet rs = project.executeQuery()) {
                    if (!rs.next()) return error("Project not found.");
                    String name = rs.getString(1);
                    try (PreparedStatement counts = c.prepareStatement(
                            "SELECT status, COUNT(*) AS total FROM tasks WHERE project_id=? GROUP BY status")) {
                        counts.setLong(1, projectId);
                        try (ResultSet countRows = counts.executeQuery()) {
                            long todo = 0, inProgress = 0, done = 0;
                            while (countRows.next()) {
                                switch (countRows.getString("status")) {
                                    case "TODO" -> todo = countRows.getLong("total");
                                    case "IN_PROGRESS" -> inProgress = countRows.getLong("total");
                                    case "DONE" -> done = countRows.getLong("total");
                                }
                            }
                            return text("Project: " + name + "\nTODO: " + todo + "\nIN_PROGRESS: " + inProgress +
                                    "\nDONE: " + done + "\nTOTAL: " + (todo + inProgress + done));
                        }
                    }
                }
            }
        } catch (IllegalArgumentException e) {
            return error(e.getMessage());
        } catch (SQLException e) {
            System.err.println("Database error while building project summary: " + e.getMessage());
            return error("Could not build the project summary. Please try again.");
        }
    }

    private static CallToolResult exportTasksToExcel(Map<String, Object> args) {
        try (Connection c = Database.connect()) {
            long projectId = requiredLong(args, "project_id");
            return text("Excel file created: " + ExcelExporter.export(c, projectId).toAbsolutePath());
        } catch (IllegalArgumentException e) {
            return error(e.getMessage());
        } catch (SQLException | java.io.IOException e) {
            System.err.println("Error while exporting to Excel: " + e.getMessage());
            return error("Could not create the Excel file.");
        }
    }

    private static CallToolResult scanProject(Map<String, Object> args) {
        try {
            PathGuard guard = PathGuard.fromConfig(System.getenv("DEVASSISTANT_ALLOWED_ROOTS"));
            java.nio.file.Path root = guard.resolveDirectory(requiredString(args, "path"));
            String report = new ProjectScanner(20_000).scan(root).toText();
            if (Boolean.TRUE.equals(args.get("read_images"))) {
                report += "\n\n" + ImageService.scan(root, number(args, "image_skip", 0));
            }
            return text(report);
        } catch (IllegalArgumentException e) {
            return error(e.getMessage());
        } catch (java.io.IOException e) {
            System.err.println("Error while scanning project: " + e.getMessage());
            return error("Could not scan the directory. Check that it exists and is readable.");
        }
    }

    private static CallToolResult getProjectStructure(Map<String, Object> args) {
        try {
            PathGuard guard = PathGuard.fromConfig(System.getenv("DEVASSISTANT_ALLOWED_ROOTS"));
            java.nio.file.Path root = guard.resolveDirectory(requiredString(args, "path"));
            return text(new ProjectStructure(4, 500).build(root));
        } catch (IllegalArgumentException e) {
            return error(e.getMessage());
        } catch (java.io.IOException e) {
            System.err.println("Error while reading project structure: " + e.getMessage());
            return error("Could not read the directory. Check that it exists and is readable.");
        }
    }

    private static boolean projectExists(Connection c, long id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT 1 FROM projects WHERE id=?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) { return rs.next(); }
        }
    }

    private static String optionalString(Map<String, Object> args, String key) {
        Object value = args.get(key);

        if (value == null) {
            return null;
        }

        if (!(value instanceof String text)) {
            throw new IllegalArgumentException(
                    "'" + key + "' must be a string."
            );
        }

        return text.trim();
    }

    private static String nullSafe(String value) { return value == null ? "" : value; }

    private interface DocumentCall { String run() throws java.io.IOException; }

    private static CallToolResult document(DocumentCall call) {
        try {
            return text(call.run());
        } catch (IllegalArgumentException e) {
            return error(e.getMessage());
        } catch (java.io.IOException e) {
            System.err.println("Document error: " + e.getClass().getSimpleName());
            return error("Could not read the document.");
        }
    }

    private static int number(Map<String, Object> args, String key, int fallback) {
        Object value = args.get(key);
        return value instanceof Number n ? n.intValue() : fallback;
    }
}
