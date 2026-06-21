package io.github.chains_project.maven_lockfile.quarkus;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.apache.maven.plugin.MojoExecutionException;

public enum QuarkusMode {
    PROD("prod"),
    TEST("test");

    private final String cliValue;

    QuarkusMode(String cliValue) {
        this.cliValue = cliValue;
    }

    public String cliValue() {
        return cliValue;
    }

    public static List<QuarkusMode> parse(String value) throws MojoExecutionException {
        if (value == null || value.trim().isEmpty()) {
            throw new MojoExecutionException("mavenLockfile.quarkusModes must not be empty");
        }
        List<QuarkusMode> modes = new ArrayList<>();
        for (String token : value.split(",")) {
            String trimmed = token.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            QuarkusMode matched = null;
            for (QuarkusMode mode : values()) {
                if (mode.cliValue.equals(trimmed)) {
                    matched = mode;
                    break;
                }
            }
            if (matched == null) {
                throw new MojoExecutionException(
                        "Unsupported Quarkus mode '" + trimmed
                                + "'. Supported modes for this maven-lockfile version: prod,test.");
            }
            if (!modes.contains(matched)) {
                modes.add(matched);
            }
        }
        if (modes.isEmpty()) {
            throw new MojoExecutionException("mavenLockfile.quarkusModes must not be empty");
        }
        return Collections.unmodifiableList(modes);
    }
}
