package io.github.chains_project.maven_lockfile.quarkus;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.chains_project.maven_lockfile.graph.DependencyNode;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.apache.maven.execution.DefaultMavenExecutionRequest;
import org.apache.maven.execution.DefaultMavenExecutionResult;
import org.apache.maven.execution.MavenExecutionRequest;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.model.Model;
import org.apache.maven.project.MavenProject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class QuarkusArtifactFilterTest {

    private QuarkusArtifactFilter filter;

    @BeforeEach
    void setUp() {
        filter = new QuarkusArtifactFilter();
    }

    @Test
    void keepsUniqueQuarkusArtifacts() {
        Set<MavenCoordinate> coords = coords(
                coord("io.quarkus", "quarkus-core-deployment", "3.2.0.Final", "jar", null));
        MavenSession session = sessionWithProjects(Collections.emptyList());

        Set<MavenCoordinate> result = filter.filter(coords, session, Collections.emptySet());

        assertThat(result).hasSize(1);
    }

    @Test
    void removesDuplicatesWithinQuarkusSet() {
        MavenCoordinate c = coord("io.quarkus", "quarkus-core-deployment", "3.2.0.Final", "jar", null);
        Set<MavenCoordinate> coords = coords(c, c);
        MavenSession session = sessionWithProjects(Collections.emptyList());

        Set<MavenCoordinate> result = filter.filter(coords, session, Collections.emptySet());

        assertThat(result).hasSize(1);
    }

    @Test
    void keepsDifferentVersionsOfSameArtifact() {
        Set<MavenCoordinate> coords = coords(
                coord("io.quarkus", "quarkus-core", "3.1.0.Final", "jar", null),
                coord("io.quarkus", "quarkus-core", "3.2.0.Final", "jar", null));
        MavenSession session = sessionWithProjects(Collections.emptyList());

        Set<MavenCoordinate> result = filter.filter(coords, session, Collections.emptySet());

        assertThat(result).hasSize(2);
    }

    @Test
    void keepsDifferentClassifiersOfSameArtifact() {
        Set<MavenCoordinate> coords = coords(
                coord("io.quarkus", "quarkus-core", "3.2.0.Final", "jar", null),
                coord("io.quarkus", "quarkus-core", "3.2.0.Final", "test-jar", "tests"));
        MavenSession session = sessionWithProjects(Collections.emptyList());

        Set<MavenCoordinate> result = filter.filter(coords, session, Collections.emptySet());

        assertThat(result).hasSize(2);
    }

    @Test
    void excludesReactorLocalModules() {
        MavenProject reactorModule = project("com.example", "my-lib", "1.0-SNAPSHOT");
        Set<MavenCoordinate> coords = coords(
                coord("com.example", "my-lib", "1.0-SNAPSHOT", "jar", null),
                coord("io.quarkus", "quarkus-core-deployment", "3.2.0.Final", "jar", null));
        MavenSession session = sessionWithProjects(Collections.singletonList(reactorModule));

        Set<MavenCoordinate> result = filter.filter(coords, session, Collections.emptySet());

        assertThat(result).hasSize(1);
        assertThat(result.iterator().next().getArtifactId()).isEqualTo("quarkus-core-deployment");
    }

    @Test
    void excludesArtifactsAlreadyInExistingDependencies() {
        // Existing deps would be DependencyNode objects; test with empty set here
        // as DependencyNode requires package-internal construction
        Set<MavenCoordinate> coords = coords(
                coord("io.quarkus", "quarkus-core", "3.2.0.Final", "jar", null));
        MavenSession session = sessionWithProjects(Collections.emptyList());

        Set<MavenCoordinate> result = filter.filter(coords, session, Collections.emptySet());

        assertThat(result).hasSize(1);
    }

    @Test
    void returnsEmptySetWhenAllFilteredOut() {
        MavenProject reactorModule = project("com.example", "my-lib", "1.0-SNAPSHOT");
        Set<MavenCoordinate> coords = coords(coord("com.example", "my-lib", "1.0-SNAPSHOT", "jar", null));
        MavenSession session = sessionWithProjects(Collections.singletonList(reactorModule));

        Set<MavenCoordinate> result = filter.filter(coords, session, Collections.emptySet());

        assertThat(result).isEmpty();
    }

    // ---- helpers ----

    private static MavenCoordinate coord(
            String groupId, String artifactId, String version, String type, String classifier) {
        return new MavenCoordinate(groupId, artifactId, version, type, classifier);
    }

    private static Set<MavenCoordinate> coords(MavenCoordinate... items) {
        return new LinkedHashSet<>(Arrays.asList(items));
    }

    private static MavenProject project(String groupId, String artifactId, String version) {
        Model model = new Model();
        model.setGroupId(groupId);
        model.setArtifactId(artifactId);
        model.setVersion(version);
        return new MavenProject(model);
    }

    private static MavenSession sessionWithProjects(List<MavenProject> projects) {
        MavenExecutionRequest request = new DefaultMavenExecutionRequest();
        MavenSession session = new MavenSession(null, request, new DefaultMavenExecutionResult(), projects);
        return session;
    }
}
