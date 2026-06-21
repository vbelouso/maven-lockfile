package io.github.chains_project.maven_lockfile;

import io.github.chains_project.maven_lockfile.checksum.AbstractChecksumCalculator;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.project.MavenProject;
import org.eclipse.aether.RepositorySystem;

public final class AugmenterContext {

    private final MavenProject project;
    private final MavenSession session;
    private final AbstractChecksumCalculator checksumCalculator;
    private final RepositorySystem repositorySystem;

    public AugmenterContext(
            MavenProject project,
            MavenSession session,
            AbstractChecksumCalculator checksumCalculator,
            RepositorySystem repositorySystem) {
        this.project = project;
        this.session = session;
        this.checksumCalculator = checksumCalculator;
        this.repositorySystem = repositorySystem;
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

    public RepositorySystem getRepositorySystem() {
        return repositorySystem;
    }
}
