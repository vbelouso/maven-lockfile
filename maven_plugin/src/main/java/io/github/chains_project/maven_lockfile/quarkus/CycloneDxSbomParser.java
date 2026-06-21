package io.github.chains_project.maven_lockfile.quarkus;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.FileReader;
import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;
import org.apache.maven.plugin.MojoExecutionException;

public class CycloneDxSbomParser {

    private final MavenPurlCoordinateExtractor extractor;

    public CycloneDxSbomParser(MavenPurlCoordinateExtractor extractor) {
        this.extractor = extractor;
    }

    public Set<MavenCoordinate> parse(Path sbomFile) throws MojoExecutionException {
        try (FileReader reader = new FileReader(sbomFile.toFile())) {
            JsonElement root = JsonParser.parseReader(reader);
            if (!root.isJsonObject()) {
                throw new MojoExecutionException(
                        "Generated Quarkus dependency SBOM is not a valid JSON object: " + sbomFile);
            }
            JsonElement componentsEl = root.getAsJsonObject().get("components");
            if (componentsEl == null || !componentsEl.isJsonArray()) {
                return new LinkedHashSet<>();
            }
            JsonArray components = componentsEl.getAsJsonArray();
            Set<MavenCoordinate> result = new LinkedHashSet<>();
            for (JsonElement el : components) {
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonElement purlEl = el.getAsJsonObject().get("purl");
                if (purlEl == null || purlEl.isJsonNull()) {
                    continue;
                }
                String purl = purlEl.getAsString();
                if (purl == null || purl.isBlank()) {
                    continue;
                }
                extractor.extract(purl).ifPresent(result::add);
            }
            return result;
        } catch (IOException e) {
            throw new MojoExecutionException(
                    "Generated Quarkus dependency SBOM for could not be parsed as CycloneDX JSON: " + sbomFile, e);
        }
    }
}
