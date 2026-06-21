package io.github.chains_project.maven_lockfile.quarkus;

import com.github.packageurl.MalformedPackageURLException;
import com.github.packageurl.PackageURL;
import io.github.chains_project.maven_lockfile.reporting.PluginLogManager;
import java.util.Map;
import java.util.Optional;
import org.apache.maven.plugin.MojoExecutionException;

public class MavenPurlCoordinateExtractor {

    public Optional<MavenCoordinate> extract(String purlString) throws MojoExecutionException {
        if (purlString == null || purlString.isBlank()) {
            return Optional.empty();
        }

        PackageURL purl;
        try {
            purl = new PackageURL(purlString);
        } catch (MalformedPackageURLException e) {
            if (!purlString.startsWith("pkg:maven")) {
                PluginLogManager.getLog().debug("Ignoring malformed non-Maven PURL: " + purlString);
                return Optional.empty();
            }
            throw new MojoExecutionException(
                    "Malformed pkg:maven PURL in Quarkus dependency SBOM: " + purlString, e);
        }

        if (!"maven".equals(purl.getType())) {
            return Optional.empty();
        }

        String groupId = purl.getNamespace();
        String artifactId = purl.getName();
        String version = purl.getVersion();

        if (groupId == null || groupId.isEmpty()) {
            throw new MojoExecutionException("Missing groupId (namespace) in pkg:maven PURL: " + purlString);
        }
        if (artifactId == null || artifactId.isEmpty()) {
            throw new MojoExecutionException("Missing artifactId (name) in pkg:maven PURL: " + purlString);
        }
        if (version == null || version.isEmpty()) {
            throw new MojoExecutionException("Missing version in pkg:maven PURL: " + purlString);
        }

        Map<String, String> qualifiers = purl.getQualifiers();
        String type = (qualifiers != null && qualifiers.containsKey("type")) ? qualifiers.get("type") : "jar";
        String classifier = (qualifiers != null) ? qualifiers.get("classifier") : null;

        return Optional.of(new MavenCoordinate(groupId, artifactId, version, type, classifier));
    }
}
