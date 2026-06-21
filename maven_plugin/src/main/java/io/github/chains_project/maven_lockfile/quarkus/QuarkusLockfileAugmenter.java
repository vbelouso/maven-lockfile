package io.github.chains_project.maven_lockfile.quarkus;

import io.github.chains_project.maven_lockfile.AugmenterContext;
import io.github.chains_project.maven_lockfile.LockfileGraphAugmenter;
import io.github.chains_project.maven_lockfile.checksum.AbstractChecksumCalculator;
import io.github.chains_project.maven_lockfile.checksum.RepositoryInformation;
import io.github.chains_project.maven_lockfile.data.ArtifactId;
import io.github.chains_project.maven_lockfile.data.ArtifactType;
import io.github.chains_project.maven_lockfile.data.Classifier;
import io.github.chains_project.maven_lockfile.data.GroupId;
import io.github.chains_project.maven_lockfile.data.MavenScope;
import io.github.chains_project.maven_lockfile.data.VersionNumber;
import io.github.chains_project.maven_lockfile.graph.DependencyGraph;
import io.github.chains_project.maven_lockfile.graph.DependencyNode;
import io.github.chains_project.maven_lockfile.reporting.PluginLogManager;
import java.util.Set;
import org.apache.maven.artifact.Artifact;
import org.apache.maven.artifact.DefaultArtifact;
import org.apache.maven.artifact.handler.DefaultArtifactHandler;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.project.MavenProject;

public class QuarkusLockfileAugmenter implements LockfileGraphAugmenter {

    private final QuarkusProjectDetector detector;
    private final ForkedQuarkusSbomResolver sbomResolver;
    private final QuarkusArtifactFilter filter;
    private final QuarkusLockfileConfig config;

    public QuarkusLockfileAugmenter(
            QuarkusProjectDetector detector,
            ForkedQuarkusSbomResolver sbomResolver,
            QuarkusArtifactFilter filter,
            QuarkusLockfileConfig config) {
        this.detector = detector;
        this.sbomResolver = sbomResolver;
        this.filter = filter;
        this.config = config;
    }

    @Override
    public void augment(DependencyGraph graph, AugmenterContext ctx) throws MojoExecutionException {
        MavenProject project = ctx.getProject();
        MavenSession session = ctx.getSession();
        AbstractChecksumCalculator checksumCalculator = ctx.getChecksumCalculator();

        if (!detector.isQuarkusProject(project)) {
            if (config.isFailOnMissingPlugin()) {
                throw new MojoExecutionException(String.format(
                        "Quarkus-aware dependency locking was enabled, but no applied "
                                + "io.quarkus:quarkus-maven-plugin was found for module '%s'.%n"
                                + "Declare the Quarkus Maven plugin in <build><plugins>, or disable "
                                + "mavenLockfile.includeQuarkus for this module.",
                        project.getArtifactId()));
            }
            PluginLogManager.getLog()
                    .warn(String.format(
                            "[maven-lockfile] includeQuarkus=true but module '%s' has no applied "
                                    + "io.quarkus:quarkus-maven-plugin. Skipping Quarkus augmentation.",
                            project.getArtifactId()));
            return;
        }

        Set<MavenCoordinate> quarkusCoords = sbomResolver.resolve(project, session, config);
        Set<MavenCoordinate> filtered = filter.filter(quarkusCoords, session, graph.getDependencySet());

        if (filtered.isEmpty()) {
            PluginLogManager.getLog()
                    .info("[maven-lockfile] No additional Quarkus build-time artifacts to merge.");
            return;
        }

        int added = 0;
        int unresolved = 0;

        for (MavenCoordinate coord : filtered) {
            DependencyNode node = resolveToNode(coord, checksumCalculator);
            if (node != null) {
                graph.addRoot(node);
                added++;
            } else {
                unresolved++;
            }
        }

        PluginLogManager.getLog()
                .info(String.format(
                        "[maven-lockfile] Quarkus augmentation: added=%d unresolved=%d total_candidates=%d",
                        added, unresolved, filtered.size()));
        if (unresolved > 0) {
            PluginLogManager.getLog()
                    .warn(String.format(
                            "[maven-lockfile] %d Quarkus artifact(s) could not be resolved and were skipped."
                                    + " Check WARN lines above for details.",
                            unresolved));
        }
    }

    private DependencyNode resolveToNode(MavenCoordinate coord, AbstractChecksumCalculator checksumCalculator) {
        try {
            Artifact artifact = new DefaultArtifact(
                    coord.getGroupId(),
                    coord.getArtifactId(),
                    coord.getVersion(),
                    "compile",
                    coord.getType(),
                    coord.getClassifier(),
                    new DefaultArtifactHandler(coord.getType()));

            String checksum = checksumCalculator.calculateArtifactChecksum(artifact);
            RepositoryInformation repoInfo = checksumCalculator.getArtifactResolvedField(artifact);

            if (checksum == null || checksum.isBlank()) {
                PluginLogManager.getLog()
                        .warn("[maven-lockfile] No checksum for Quarkus artifact: " + coord);
                return null;
            }
            if (repoInfo == null) {
                PluginLogManager.getLog()
                        .warn("[maven-lockfile] No repository info for Quarkus artifact: " + coord);
                return null;
            }

            DependencyNode node = DependencyNode.createExternalNode(
                    ArtifactId.of(coord.getArtifactId()),
                    GroupId.of(coord.getGroupId()),
                    VersionNumber.of(coord.getVersion()),
                    Classifier.of(coord.getClassifier()),
                    ArtifactType.of(coord.getType()),
                    MavenScope.COMPILE,
                    repoInfo.getResolvedUrl(),
                    repoInfo.getRepositoryId(),
                    checksumCalculator.getChecksumAlgorithm(),
                    checksum);
            node.setSelectedVersion(coord.getVersion());
            node.setIncluded(true);
            return node;
        } catch (RuntimeException e) {
            PluginLogManager.getLog()
                    .warn("[maven-lockfile] Could not resolve Quarkus artifact " + coord + ": " + e.getMessage());
            return null;
        }
    }
}
