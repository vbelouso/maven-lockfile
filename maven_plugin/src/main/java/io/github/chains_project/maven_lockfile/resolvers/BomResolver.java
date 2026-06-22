package io.github.chains_project.maven_lockfile.resolvers;

import io.github.chains_project.maven_lockfile.checksum.AbstractChecksumCalculator;
import io.github.chains_project.maven_lockfile.data.ArtifactId;
import io.github.chains_project.maven_lockfile.data.GroupId;
import io.github.chains_project.maven_lockfile.data.Pom;
import io.github.chains_project.maven_lockfile.data.VersionNumber;
import io.github.chains_project.maven_lockfile.graph.DependencyGraph;
import io.github.chains_project.maven_lockfile.reporting.PluginLogManager;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.apache.maven.artifact.DefaultArtifact;
import org.apache.maven.artifact.handler.DefaultArtifactHandler;
import org.apache.maven.artifact.repository.ArtifactRepository;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.model.Dependency;
import org.apache.maven.project.MavenProject;

public class BomResolver {
    private final MavenSession session;

    @SuppressWarnings("deprecation")
    private final List<ArtifactRepository> repositories;

    private final AbstractChecksumCalculator checksumCalculator;

    @SuppressWarnings("deprecation")
    public BomResolver(
            MavenSession session,
            List<ArtifactRepository> repositories,
            AbstractChecksumCalculator checksumCalculator) {
        this.session = session;
        this.repositories = repositories;
        this.checksumCalculator = checksumCalculator;
    }

    /**
     * Resolve all the BOM POMs for a project.
     *
     * @param project The project to resolve the BOM POMs from.
     * @return A set containing all the resolved BOM POMs.
     */
    public Set<Pom> resolveForProject(MavenProject project) {
        var model = project.getOriginalModel();
        var dependencyManagement = model.getDependencyManagement();
        var projectBuilder = new ProjectBuilder(session, repositories);
        var boms = new TreeSet<Pom>();

        if (dependencyManagement == null
                || dependencyManagement.getDependencies().isEmpty()) {
            return Collections.emptySet();
        }

        for (Dependency dependency : dependencyManagement.getDependencies()) {
            // A BOM POM always has type=pom and scope=import
            if ("pom".equals(dependency.getType()) && "import".equals(dependency.getScope())) {
                var resolvedGroupId = resolvePlaceholder(dependency.getGroupId(), project);
                var resolvedArtifactId = resolvePlaceholder(dependency.getArtifactId(), project);
                var resolvedVersion = resolvePlaceholder(dependency.getVersion(), project);
                var bomProjectOptional = projectBuilder.buildFromGav(
                        resolvedGroupId, resolvedArtifactId, resolvedVersion);

                if (bomProjectOptional.isEmpty()) {
                    PluginLogManager.getLog().warn(String.format("Could not resolve BOM for %s", dependency));
                    continue;
                }

                var bomProject = bomProjectOptional.get();
                var bomBoms = resolveForProject(bomProject);
                var bomTree = resolveBomParents(bomProject);
                if (!bomBoms.isEmpty() && bomTree != null) {
                    bomTree.setBoms(bomBoms);
                }
                boms.add(bomTree);
                continue;
            }

            // Some platforms (for example Quarkus) expose required managed metadata artifacts
            // (e.g. type=properties/json) via dependencyManagement. Include them so hermetic
            // builds can resolve plugin/bootstrap metadata without network access.
            if (isManagedMetadataType(dependency.getType())) {
                Pom metadataPom = resolveManagedMetadataArtifact(dependency, project);
                if (metadataPom != null) {
                    boms.add(metadataPom);
                }
                continue;
            }

            // Quarkus native bootstrap can resolve additional extension artifacts that are only present
            // as managed jar entries in the imported platform BOM. Include those as explicit lock entries
            // to keep hermetic/offline builds complete.
            if (shouldIncludeManagedJarArtifact(project, dependency)) {
                Pom managedPom = resolveManagedMetadataArtifact(dependency, project);
                if (managedPom != null) {
                    boms.add(managedPom);
                }
            }
        }

        return boms;
    }

    /**
     * Resolve the BOM POMs for all the dependencies in a DependencyGraph.
     *
     * @param graph The dependency graph
     */
    @SuppressWarnings("deprecation")
    public void resolveBomsForDependencies(DependencyGraph graph) {
        ProjectBuilder projectBuilder = new ProjectBuilder(session, repositories);
        BomResolver bomResolver = new BomResolver(session, repositories, checksumCalculator);

        graph.getDependencySet().forEach(node -> {
            var projectOptional = projectBuilder.buildFromGav(
                    node.getGroupId().getValue(),
                    node.getArtifactId().getValue(),
                    node.getVersion().getValue());

            if (projectOptional.isEmpty()) {
                PluginLogManager.getLog().warn(String.format("Skipping BOM resolution for %s", node));
                return;
            }

            Set<Pom> boms = bomResolver.resolveForProject(projectOptional.get());

            if (!boms.isEmpty()) {
                // TODO: Avoid the mutation of the graph within this function
                node.setBoms(boms);
            }
        });
    }

    String resolvePlaceholder(String value, MavenProject project) {
        if (value == null) {
            return null;
        }
        String current = value;
        // Resolve nested placeholders up to a small bounded depth.
        for (int i = 0; i < 5; i++) {
            if (!(current.startsWith("${") && current.endsWith("}"))) {
                return current;
            }
            String propertyName = current.substring(2, current.length() - 1);
            String resolved = resolveProperty(propertyName, project);
            if (resolved == null || resolved.equals(current)) {
                return current;
            }
            current = resolved;
        }
        return current;
    }

    private String resolveProperty(String propertyName, MavenProject project) {
        if ("project.version".equals(propertyName) || "pom.version".equals(propertyName)) {
            if (project.getVersion() != null) {
                return project.getVersion();
            }
            if (project.getModel().getVersion() != null) {
                return project.getModel().getVersion();
            }
            if (project.getOriginalModel() != null && project.getOriginalModel().getVersion() != null) {
                return project.getOriginalModel().getVersion();
            }
        }

        if ("project.groupId".equals(propertyName) || "pom.groupId".equals(propertyName)) {
            if (project.getGroupId() != null) {
                return project.getGroupId();
            }
            if (project.getModel().getGroupId() != null) {
                return project.getModel().getGroupId();
            }
            if (project.getOriginalModel() != null && project.getOriginalModel().getGroupId() != null) {
                return project.getOriginalModel().getGroupId();
            }
        }

        if ("project.artifactId".equals(propertyName) || "pom.artifactId".equals(propertyName)) {
            if (project.getArtifactId() != null) {
                return project.getArtifactId();
            }
            if (project.getModel().getArtifactId() != null) {
                return project.getModel().getArtifactId();
            }
            if (project.getOriginalModel() != null && project.getOriginalModel().getArtifactId() != null) {
                return project.getOriginalModel().getArtifactId();
            }
        }

        // Check interpolated model properties first.
        var modelProps = project.getModel().getProperties();
        if (modelProps != null) {
            var resolved = modelProps.getProperty(propertyName);
            if (resolved != null) {
                return resolved;
            }
        }

        // Fall back to original model properties.
        if (project.getOriginalModel() != null && project.getOriginalModel().getProperties() != null) {
            var resolved = project.getOriginalModel().getProperties().getProperty(propertyName);
            if (resolved != null) {
                return resolved;
            }
        }

        return null;
    }

    private Pom resolveBomParents(MavenProject start) {
        List<MavenProject> projects = new ArrayList<>();
        Pom current = null;

        if (!start.hasParent()) {
            return mavenProjectToBom(start, checksumCalculator, null);
        }

        while (start.hasParent()) {
            projects.add(start);
            start = start.getParent();
        }
        projects.add(start);

        Collections.reverse(projects);

        for (MavenProject project : projects) {
            if (current == null) {
                current = mavenProjectToBom(project, checksumCalculator, null);
            } else {
                var bom = mavenProjectToBom(project, checksumCalculator, current);
                current = bom;
            }
            var bomBoms = resolveForProject(project);
            if (!bomBoms.isEmpty()) {
                current.setBoms(bomBoms);
            }
        }

        return current;
    }

    private static Pom mavenProjectToBom(
            MavenProject project, AbstractChecksumCalculator checksumCalculator, Pom parent) {
        var dependency = project.getModel();

        var repoInfo = checksumCalculator.getArtifactResolvedField(project.getArtifact());
        var checksum = checksumCalculator.calculateArtifactChecksum(project.getArtifact());
        var checksumAlgorithm = checksumCalculator.getChecksumAlgorithm();

        return new Pom(
                GroupId.of(dependency.getGroupId()),
                ArtifactId.of(dependency.getArtifactId()),
                VersionNumber.of(dependency.getVersion()),
                null,
                repoInfo.getResolvedUrl(),
                repoInfo.getRepositoryId(),
                checksumAlgorithm,
                checksum,
                parent);
    }

    private Pom resolveManagedMetadataArtifact(Dependency dependency, MavenProject project) {
        var resolvedGroupId = resolvePlaceholder(dependency.getGroupId(), project);
        var resolvedArtifactId = resolvePlaceholder(dependency.getArtifactId(), project);
        var resolvedVersion = resolvePlaceholder(dependency.getVersion(), project);
        var resolvedClassifier = resolvePlaceholder(dependency.getClassifier(), project);
        var resolvedType = resolvePlaceholder(dependency.getType(), project);

        if (resolvedGroupId == null
                || resolvedArtifactId == null
                || resolvedVersion == null
                || resolvedType == null) {
            return null;
        }

        try {
            var artifact = new DefaultArtifact(
                    resolvedGroupId,
                    resolvedArtifactId,
                    resolvedVersion,
                    dependency.getScope(),
                    resolvedType,
                    resolvedClassifier,
                    new DefaultArtifactHandler(resolvedType));

            var checksum = checksumCalculator.calculateArtifactChecksum(artifact);
            var repoInfo = checksumCalculator.getArtifactResolvedField(artifact);
            if (checksum == null
                    || checksum.isBlank()
                    || repoInfo == null
                    || repoInfo.getResolvedUrl() == null
                    || repoInfo.getResolvedUrl().getValue() == null
                    || repoInfo.getResolvedUrl().getValue().isBlank()) {
                return null;
            }

            // Resolve parent POM chain so Hermeto downloads parent POMs needed for
            // offline artifact descriptor resolution (e.g. quarkus-relocations-parent).
            // Uses a flat (non-recursive) walk to avoid triggering BOM processing loops.
            Pom parentPom = null;
            var mavenProjectOpt = new ProjectBuilder(session, repositories)
                    .buildFromGav(resolvedGroupId, resolvedArtifactId, resolvedVersion);
            if (mavenProjectOpt.isPresent()) {
                MavenProject mp = mavenProjectOpt.get();
                if (mp.hasParent() && mp.getParent() != null) {
                    parentPom = buildFlatParentChain(mp.getParent());
                }
            }

            return new Pom(
                    GroupId.of(resolvedGroupId),
                    ArtifactId.of(resolvedArtifactId),
                    VersionNumber.of(resolvedVersion),
                    null,
                    repoInfo.getResolvedUrl(),
                    repoInfo.getRepositoryId(),
                    checksumCalculator.getChecksumAlgorithm(),
                    checksum,
                    parentPom);
        } catch (RuntimeException e) {
            PluginLogManager.getLog()
                    .warn(String.format(
                            "Could not resolve managed metadata artifact %s:%s:%s:%s",
                            resolvedGroupId, resolvedArtifactId, resolvedType, resolvedVersion));
            return null;
        }
    }

    private Pom buildFlatParentChain(MavenProject start) {
        List<MavenProject> projects = new ArrayList<>();
        MavenProject current = start;
        while (current != null) {
            projects.add(current);
            current = current.hasParent() ? current.getParent() : null;
        }
        Collections.reverse(projects);
        Pom chain = null;
        for (MavenProject p : projects) {
            chain = mavenProjectToBom(p, checksumCalculator, chain);
        }
        return chain;
    }

    private boolean isManagedMetadataType(String type) {
        return "properties".equals(type) || "json".equals(type);
    }

    private boolean shouldIncludeManagedJarArtifact(MavenProject project, Dependency dependency) {
        if (project == null || dependency == null || dependency.getGroupId() == null) {
            return false;
        }
        boolean quarkusPlatformBom = "io.quarkus.platform".equals(project.getGroupId())
                && "quarkus-bom".equals(project.getArtifactId());
        boolean jarType = dependency.getType() == null || "jar".equals(dependency.getType());
        return quarkusPlatformBom
                && jarType
                && dependency.getClassifier() == null
                && dependency.getGroupId().startsWith("io.quarkus");
    }
}
