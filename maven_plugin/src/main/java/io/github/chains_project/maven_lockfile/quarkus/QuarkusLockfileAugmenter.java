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
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.apache.maven.artifact.Artifact;
import org.apache.maven.artifact.DefaultArtifact;
import org.apache.maven.artifact.handler.DefaultArtifactHandler;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.project.MavenProject;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.RepositorySystemSession;
import org.eclipse.aether.collection.CollectRequest;
import org.eclipse.aether.graph.Dependency;
import org.eclipse.aether.repository.RemoteRepository;
import org.eclipse.aether.resolution.DependencyRequest;
import org.eclipse.aether.resolution.DependencyResolutionException;
import org.eclipse.aether.resolution.DependencyResult;
import org.eclipse.aether.util.artifact.JavaScopes;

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
        RepositorySystem repositorySystem = ctx.getRepositorySystem();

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

        // Step 1: get top-level Quarkus artifacts from SBOM
        Set<MavenCoordinate> sbomCoords = sbomResolver.resolve(project, session, config);

        // Add deployment artifacts for provided-scoped Quarkus extensions.
        // quarkus:dependency-sbom skips provided-scoped extensions; their deployment
        // JARs are discovered by Quarkus bootstrap via META-INF/quarkus-extension.yaml,
        // not via Maven deps, so Aether can't find them transitively.
        sbomCoords.addAll(deploymentCoordsForProvidedExtensions(project));
        PluginLogManager.getLog()
                .info(String.format("[maven-lockfile] SBOM yielded %d Quarkus coordinates.", sbomCoords.size()));

        // Step 2: resolve full Maven transitive closure of all SBOM artifacts in one
        // Aether call so that internal Quarkus artifacts (e.g. quarkus-vertx-http-dev-ui-spi)
        // and their parent POM chains are captured, even when absent from the SBOM itself.
        Set<MavenCoordinate> fullClosure = resolveTransitiveClosure(
                sbomCoords, project, session, repositorySystem);
        PluginLogManager.getLog()
                .info(String.format(
                        "[maven-lockfile] Transitive closure of SBOM: %d artifacts.", fullClosure.size()));

        // Step 3: remove reactor modules and artifacts already in the existing Maven graph
        Set<MavenCoordinate> filtered = filter.filter(fullClosure, session, graph.getDependencySet());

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
                        "[maven-lockfile] Quarkus augmentation: added=%d unresolved=%d filtered=%d sbom=%d closure=%d",
                        added, unresolved, filtered.size(), sbomCoords.size(), fullClosure.size()));
        if (unresolved > 0) {
            PluginLogManager.getLog()
                    .warn(String.format(
                            "[maven-lockfile] %d Quarkus artifact(s) could not be resolved and were skipped.",
                            unresolved));
        }
    }

    private Set<MavenCoordinate> deploymentCoordsForProvidedExtensions(MavenProject project) {
        Set<MavenCoordinate> result = new LinkedHashSet<>();
        if (project.getDependencies() == null) {
            return result;
        }
        for (org.apache.maven.model.Dependency dep : project.getDependencies()) {
            if (!"provided".equals(dep.getScope()) && !"test".equals(dep.getScope())) {
                continue;
            }
            String gid = dep.getGroupId();
            if (gid == null || (!gid.startsWith("io.quarkus") && !gid.startsWith("io.quarkiverse"))) {
                continue;
            }
            String deploymentArtifactId = dep.getArtifactId() + "-deployment";
            result.add(new MavenCoordinate(gid, deploymentArtifactId, dep.getVersion(), "jar", null));
        }
        if (!result.isEmpty()) {
            PluginLogManager.getLog()
                    .info(String.format(
                            "[maven-lockfile] Added %d deployment coord(s) from provided/test-scoped extensions.",
                            result.size()));
        }
        return result;
    }

    private Set<MavenCoordinate> resolveTransitiveClosure(
            Set<MavenCoordinate> sbomCoords,
            MavenProject project,
            MavenSession session,
            RepositorySystem repositorySystem)
            throws MojoExecutionException {

        if (sbomCoords.isEmpty()) {
            return new LinkedHashSet<>();
        }

        RepositorySystemSession repoSession = session.getRepositorySession();
        List<RemoteRepository> repositories = project.getRemoteProjectRepositories();

        CollectRequest collectRequest = new CollectRequest();
        for (MavenCoordinate coord : sbomCoords) {
            org.eclipse.aether.artifact.Artifact aetherArtifact = new org.eclipse.aether.artifact.DefaultArtifact(
                    coord.getGroupId(),
                    coord.getArtifactId(),
                    coord.getClassifier(),
                    coord.getType(),
                    coord.getVersion());
            collectRequest.addDependency(new Dependency(aetherArtifact, JavaScopes.COMPILE));
        }
        collectRequest.setRepositories(repositories);

        // Apply project's dependencyManagement (including Quarkus BOM) so that
        // version mediation produces the same artifact versions Quarkus uses at build time.
        List<Dependency> managedDeps = toAetherManagedDeps(project);
        if (!managedDeps.isEmpty()) {
            collectRequest.setManagedDependencies(managedDeps);
        }

        // Accept all scopes except test. Quarkus SPI artifacts (e.g. quarkus-vertx-http-dev-ui-spi)
        // are declared as provided in deployment artifact POMs. Maven needs to read their POM
        // descriptors offline even though provided scope is not transitively resolved by default.
        // Excluding test-only deps keeps the lockfile focused on build-time artifacts.
        DependencyRequest dependencyRequest = new DependencyRequest(
                collectRequest,
                (node, parents) -> {
                    org.eclipse.aether.graph.Dependency dep = node.getDependency();
                    return dep == null || !JavaScopes.TEST.equals(dep.getScope());
                });

        DependencyResult result;
        try {
            result = repositorySystem.resolveDependencies(repoSession, dependencyRequest);
        } catch (DependencyResolutionException e) {
            // Partial results are still useful — log and continue with what resolved.
            PluginLogManager.getLog()
                    .warn("[maven-lockfile] Transitive resolution had errors (partial results used): "
                            + e.getMessage());
            result = e.getResult();
        }

        Set<MavenCoordinate> closure = new LinkedHashSet<>();
        if (result != null && result.getRoot() != null) {
            collectNodes(result.getRoot(), closure);
        }
        return closure;
    }

    private List<Dependency> toAetherManagedDeps(MavenProject project) {
        List<Dependency> managed = new ArrayList<>();
        if (project.getDependencyManagement() == null
                || project.getDependencyManagement().getDependencies() == null) {
            return managed;
        }
        for (org.apache.maven.model.Dependency d : project.getDependencyManagement().getDependencies()) {
            if (d.getGroupId() == null || d.getArtifactId() == null || d.getVersion() == null) {
                continue;
            }
            String type = d.getType() != null ? d.getType() : "jar";
            org.eclipse.aether.artifact.Artifact a = new org.eclipse.aether.artifact.DefaultArtifact(
                    d.getGroupId(), d.getArtifactId(), d.getClassifier(), type, d.getVersion());
            managed.add(new Dependency(a, d.getScope() != null ? d.getScope() : JavaScopes.COMPILE));
        }
        return managed;
    }

    private void collectNodes(org.eclipse.aether.graph.DependencyNode node, Set<MavenCoordinate> result) {
        for (org.eclipse.aether.graph.DependencyNode child : node.getChildren()) {
            org.eclipse.aether.artifact.Artifact a = child.getArtifact();
            if (a != null) {
                String type = (a.getExtension() != null && !a.getExtension().isEmpty()) ? a.getExtension() : "jar";
                String classifier = (a.getClassifier() != null && !a.getClassifier().isEmpty())
                        ? a.getClassifier()
                        : null;
                result.add(new MavenCoordinate(a.getGroupId(), a.getArtifactId(), a.getVersion(), type, classifier));
                collectNodes(child, result);
            }
        }
    }

    private DependencyNode resolveToNode(MavenCoordinate coord, AbstractChecksumCalculator checksumCalculator) {
        try {
            String effectiveType = coord.getType();
            Artifact artifact = new DefaultArtifact(
                    coord.getGroupId(),
                    coord.getArtifactId(),
                    coord.getVersion(),
                    "compile",
                    effectiveType,
                    coord.getClassifier(),
                    new DefaultArtifactHandler(effectiveType));

            String checksum = checksumCalculator.calculateArtifactChecksum(artifact);
            RepositoryInformation repoInfo = checksumCalculator.getArtifactResolvedField(artifact);

            // Relocation artifacts have only a POM, no JAR. Fall back to type=pom so
            // resolveParentsAndBomsForDependencies picks up their parent POM chain
            // (e.g. quarkus-relocations-parent) which Hermeto needs for offline builds.
            if ((checksum == null || checksum.isBlank()) && !"pom".equals(effectiveType)) {
                effectiveType = "pom";
                artifact = new DefaultArtifact(
                        coord.getGroupId(),
                        coord.getArtifactId(),
                        coord.getVersion(),
                        "compile",
                        effectiveType,
                        coord.getClassifier(),
                        new DefaultArtifactHandler(effectiveType));
                checksum = checksumCalculator.calculateArtifactChecksum(artifact);
                repoInfo = checksumCalculator.getArtifactResolvedField(artifact);
            }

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
                    ArtifactType.of(effectiveType),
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
