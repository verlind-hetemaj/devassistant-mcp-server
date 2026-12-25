# Claude Desktop setup

1. Build the project with `mvn clean package`.
2. Copy the absolute path to `target/devassistant-mcp-server-1.0.0-all.jar`.
3. Open Claude Desktop's `claude_desktop_config.json`.
4. Add the `devassistant` server entry from the README, updating the JAR path.
5. Save the file and completely restart Claude Desktop.
6. Check the developer/integrations area for the server and its six tools.

If the server does not start, verify `java --version`, the JAR path, and Claude Desktop logs. Do not add console output to standard output in the Java server: STDIO is reserved for MCP JSON-RPC messages. Diagnostic messages should go to standard error.
