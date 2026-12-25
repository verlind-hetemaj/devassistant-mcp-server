# DevAssistant MCP Server

A Java-based [Model Context Protocol](https://modelcontextprotocol.io/) server that lets Claude Desktop manage software projects and development tasks through a small set of structured tools.

> Portfolio project / MVP. The server uses the official MCP Java SDK and a local H2 database. It does not send project data to an external service.

## Features

- Create and list software projects.
- Create tasks with `LOW`, `MEDIUM`, or `HIGH` priority.
- List tasks, optionally filtering by project or status.
- Update task status (`TODO`, `IN_PROGRESS`, `DONE`).
- View a project summary with task counts.
- Persist data locally in an H2 file database.
- Input schemas and validation at the MCP boundary.

## Tech stack

- Java 21
- Maven
- Official MCP Java SDK (`io.modelcontextprotocol.sdk:mcp`)
- H2 Database
- JUnit 5

## Requirements

- JDK 21 (JDK 17+ is required by the MCP Java SDK; this project is configured for Java 21)
- Maven 3.9+
- Claude Desktop

## Build

```bash
mvn clean test package
```

The runnable shaded JAR is created at:

```text
target/devassistant-mcp-server-1.0.0-all.jar
```

Run it manually:

```bash
java -jar target/devassistant-mcp-server-1.0.0-all.jar
```

The server communicates over STDIO. Do not run it in a terminal at the same time as Claude Desktop unless you are intentionally testing the protocol; standard output is reserved for MCP messages.

## Configure Claude Desktop

Open Claude Desktop's developer configuration file (`claude_desktop_config.json`) and add a server entry. Replace the JAR path with the absolute path on your computer.

### Windows example

```json
{
  "mcpServers": {
    "devassistant": {
      "command": "java",
      "args": [
        "-jar",
        "C:\\Users\\YOUR_USER\\path\\devassistant-mcp-server\\target\\devassistant-mcp-server-1.0.0-all.jar"
      ]
    }
  }
}
```

### macOS / Linux example

```json
{
  "mcpServers": {
    "devassistant": {
      "command": "java",
      "args": ["-jar", "/absolute/path/devassistant-mcp-server/target/devassistant-mcp-server-1.0.0-all.jar"]
    }
  }
}
```

Restart Claude Desktop after saving the configuration. Look for `devassistant` in Claude's available connectors/tools. The exact menu labels can vary by Claude Desktop version.

## Available MCP tools

| Tool | Required arguments | Purpose |
|---|---|---|
| `create_project` | `name` | Create a project; `description` is optional |
| `list_projects` | none | List saved projects |
| `create_task` | `project_id`, `title` | Create a task; description and priority are optional |
| `list_tasks` | none | List tasks; optional `project_id` and `status` filters |
| `update_task_status` | `task_id`, `status` | Update a task's status |
| `project_summary` | `project_id` | Count tasks by status |

## Example prompts for Claude

- "Create a project called UniLEARN and describe it as my university web project."
- "Add a high-priority task to project 1: implement registration validation."
- "Show me all tasks that are still TODO."
- "Mark task 3 as DONE."
- "Give me a progress summary for project 1."

Claude may ask you to confirm details such as project IDs. Use `list_projects` first if you do not know an ID.

## Database

By default, H2 stores data in `./data/devassistant`. The `data/` directory is created automatically by H2 when the application first connects. You can override the connection settings with environment variables:

- `DEVASSISTANT_DB_URL`
- `DEVASSISTANT_DB_USER`
- `DEVASSISTANT_DB_PASSWORD`

Do not commit local database files or credentials.

## Project structure

```text
src/
  main/java/com/verlind/devassistant/
    Database.java
    DevAssistantMcpServer.java
  test/java/com/verlind/devassistant/
docs/
.github/workflows/
.gitignore
pom.xml
README.md
LICENSE
```

## Roadmap

- [ ] Add repository and service layers with focused unit tests.
- [ ] Add MCP resources for project and task context.
- [ ] Add reusable MCP prompts for sprint planning and code reviews.
- [ ] Add pagination and richer task filters.
- [ ] Add PostgreSQL profile and Docker Compose.
- [ ] Add integration tests using an MCP test client.
- [ ] Add CI build and test workflow.

## Security notes

- This is a local STDIO server; it does not expose a network port.
- Use parameterized SQL statements.
- Treat task/project text as untrusted input when passing it to an AI model.
- Never store API keys, passwords, or private project secrets in task descriptions.

## License

MIT. See [LICENSE](LICENSE).
