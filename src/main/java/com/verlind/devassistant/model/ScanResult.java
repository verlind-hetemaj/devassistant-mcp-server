package com.verlind.devassistant.model;

import java.util.Map;

/** The result of scanning one project. */
public record ScanResult(String root, int files, int directories, long totalBytes,
                         Map<String, Integer> filesByLanguage, int skippedDirectories,
                         int unreadable, boolean truncated) {

    public String toText() {
        StringBuilder out = new StringBuilder("Project: " + root
                + "\nFiles: " + files
                + "\nDirectories: " + directories
                + "\nTotal size (bytes): " + totalBytes
                + "\nSkipped directories: " + skippedDirectories
                + "\nUnreadable entries: " + unreadable
                + "\nLanguages (files):");
        if (filesByLanguage.isEmpty()) out.append(" none of the supported ones");
        filesByLanguage.forEach((language, count) ->
                out.append("\n- ").append(language).append(": ").append(count));
        if (truncated) out.append("\nWarning: file limit reached, the results are partial.");
        return out.toString();
    }
}
