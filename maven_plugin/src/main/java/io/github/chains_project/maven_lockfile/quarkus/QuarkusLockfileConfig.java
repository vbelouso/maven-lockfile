package io.github.chains_project.maven_lockfile.quarkus;

import java.util.List;

public class QuarkusLockfileConfig {

    private final List<QuarkusMode> modes;
    private final int sbomResolverTimeoutSeconds;
    private final boolean failOnMissingPlugin;

    public QuarkusLockfileConfig(List<QuarkusMode> modes, int sbomResolverTimeoutSeconds, boolean failOnMissingPlugin) {
        this.modes = modes;
        this.sbomResolverTimeoutSeconds = sbomResolverTimeoutSeconds;
        this.failOnMissingPlugin = failOnMissingPlugin;
    }

    public List<QuarkusMode> getModes() {
        return modes;
    }

    public int getSbomResolverTimeoutSeconds() {
        return sbomResolverTimeoutSeconds;
    }

    public boolean isFailOnMissingPlugin() {
        return failOnMissingPlugin;
    }
}
