package io.github.chains_project.maven_lockfile.quarkus;

import io.github.chains_project.maven_lockfile.checksum.AbstractChecksumCalculator;
import io.github.chains_project.maven_lockfile.checksum.RepositoryInformation;
import io.github.chains_project.maven_lockfile.data.ArtifactId;
import io.github.chains_project.maven_lockfile.data.ArtifactType;
import io.github.chains_project.maven_lockfile.data.Classifier;
import io.github.chains_project.maven_lockfile.data.GroupId;
import io.github.chains_project.maven_lockfile.data.LockFile;
import io.github.chains_project.maven_lockfile.data.MavenScope;
import io.github.chains_project.maven_lockfile.data.MetaData;
import io.github.chains_project.maven_lockfile.data.VersionNumber;
import io.github.chains_project.maven_lockfile.graph.DependencyNode;
import io.github.chains_project.maven_lockfile.reporting.PluginLogManager;
import java.util.Comparator;
import java.util.Set;
import java.util.TreeSet;
import org.apache.maven.artifact.Artifact;
import org.apache.maven.artifact.DefaultArtifact;
import org.apache.maven.artifact.handler.DefaultArtifactHandler;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.project.MavenProject;

public class QuarkusLockfileAugmenter {

    private final QuarkusProjectDetector detector;
    private final ForkedQuarkusSbomResolver sbomResolver;
    private final QuarkusArtifactFilter filter;
    private final AbstractChecksumCalculator checksumCalculator;

    public QuarkusLockfileAugmenter(
            QuarkusProjectDetector detector,
            ForkedQuarkusSbomResolver sbomResolver,
            QuarkusArtifactFilter filter,
            AbstractChecksumCalculator checksumCalculator) {
        this.detector = detector;
        this.sbomResolver = sbomResolver;
        this.filter = filter;
        this.checksumCalculator = checksumCalculator;
    }

    public LockFile augment(
            LockFile lockFile, MavenProject project, MavenSession session, QuarkusLockfileConfig config)
            throws MojoExecutionException {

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
            return lockFile;
        }

        Set<MavenCoordinate> quarkusCoords = sbomResolver.resolve(project, session, config);
        Set<MavenCoordinate> filtered = filter.filter(quarkusCoords, session, lockFile.getDependencies());

        if (filtered.isEmpty()) {
            PluginLogManager.getLog()
                    .info("[maven-lockfile] No additional Quarkus build-time artifacts to merge.");
            return lockFile;
        }

        PluginLogManager.getLog()
                .info(String.format(
                        "[maven-lockfile] Merging %d Quarkus build-time artifacts into lockfile.",
                        filtered.size()));

        Set<DependencyNode> quarkusNodes =
                new TreeSet<>(Comparator.comparing(DependencyNode::getComparatorString));
        for (MavenCoordinate coord : filtered) {
            DependencyNode node = resolveToNode(coord);
            if (node != null) {
                quarkusNodes.add(node);
            }
        }

        Set<DependencyNode> augmented =
                new TreeSet<>(Comparator.comparing(DependencyNode::getComparatorString));
        augmented.addAll(lockFile.getDependencies());
        augmented.addAll(quarkusNodes);

        return new LockFile(
                lockFile.getGroupId(),
                lockFile.getName(),
                lockFile.getVersion(),
                lockFile.getPom(),
                augmented,
                lockFile.getMavenPlugins(),
                lockFile.getMavenExtensions(),
                new MetaData(lockFile.getEnvironment(), lockFile.getConfig()),
                lockFile.getBoms());
    }

    private DependencyNode resolveToNode(MavenCoordinate coord) {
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
                        .warn("[maven-lockfile] Could not compute checksum for Quarkus artifact: " + coord);
                return null;
            }
            if (repoInfo == null) {
                PluginLogManager.getLog()
                        .warn("[maven-lockfile] Could not resolve repository info for Quarkus artifact: " + coord);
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
