package io.github.chains_project.maven_lockfile;

import io.github.chains_project.maven_lockfile.checksum.AbstractChecksumCalculator;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.project.MavenProject;

public final class AugmenterContext {

    private final MavenProject project;
    private final MavenSession session;
    private final AbstractChecksumCalculator checksumCalculator;

    public AugmenterContext(
            MavenProject project, MavenSession session, AbstractChecksumCalculator checksumCalculator) {
        this.project = project;
        this.session = session;
        this.checksumCalculator = checksumCalculator;
    }

    public MavenProject getProject() {
        return project;
    }

    public MavenSession getSession() {
        return session;
    }

    public AbstractChecksumCalculator getChecksumCalculator() {
        return checksumCalculator;
    }
}
