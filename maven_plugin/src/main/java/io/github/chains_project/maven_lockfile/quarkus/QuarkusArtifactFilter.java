package io.github.chains_project.maven_lockfile.quarkus;

import io.github.chains_project.maven_lockfile.graph.DependencyNode;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;
import org.apache.maven.execution.MavenSession;

public class QuarkusArtifactFilter {

    public Set<MavenCoordinate> filter(
            Set<MavenCoordinate> quarkusCoords,
            MavenSession session,
            Set<DependencyNode> existingDependencies) {

        Set<String> reactorKeys = session.getProjects().stream()
                .map(p -> p.getGroupId() + ":" + p.getArtifactId() + ":" + p.getVersion())
                .collect(Collectors.toSet());

        Set<String> existingKeys = existingDependencies.stream()
                .map(this::nodeFullKey)
                .collect(Collectors.toSet());

        Set<String> seen = new LinkedHashSet<>();
        Set<MavenCoordinate> result = new LinkedHashSet<>();

        for (MavenCoordinate coord : quarkusCoords) {
            if (reactorKeys.contains(coord.reactorKey())) {
                continue;
            }
            String key = coord.fullKey();
            if (existingKeys.contains(key)) {
                continue;
            }
            if (seen.add(key)) {
                result.add(coord);
            }
        }
        return result;
    }

    private String nodeFullKey(DependencyNode node) {
        String groupId = node.getGroupId().getValue();
        String artifactId = node.getArtifactId().getValue();
        String version = node.getVersion().getValue();
        String type = node.getType() != null ? node.getType().getValue() : "jar";
        String classifier = node.getClassifier() != null ? node.getClassifier().getValue() : "";
        return groupId + ":" + artifactId + ":" + version + ":" + type + ":" + classifier;
    }
}
