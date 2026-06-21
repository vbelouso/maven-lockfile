package io.github.chains_project.maven_lockfile.quarkus;

import org.apache.maven.project.MavenProject;

public class QuarkusProjectDetector {

    public boolean isQuarkusProject(MavenProject project) {
        if (project == null || project.getBuildPlugins() == null) {
            return false;
        }
        return project.getBuildPlugins().stream()
                .anyMatch(plugin -> isQuarkusPluginGroupId(plugin.getGroupId())
                        && "quarkus-maven-plugin".equals(plugin.getArtifactId()));
    }

    private static boolean isQuarkusPluginGroupId(String groupId) {
        return "io.quarkus".equals(groupId) || "io.quarkus.platform".equals(groupId);
    }
}
