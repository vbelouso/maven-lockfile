package io.github.chains_project.maven_lockfile.quarkus;

import java.util.Objects;

public final class MavenCoordinate {

    private final String groupId;
    private final String artifactId;
    private final String version;
    private final String type;
    private final String classifier;

    public MavenCoordinate(String groupId, String artifactId, String version, String type, String classifier) {
        this.groupId = Objects.requireNonNull(groupId, "groupId");
        this.artifactId = Objects.requireNonNull(artifactId, "artifactId");
        this.version = Objects.requireNonNull(version, "version");
        this.type = Objects.requireNonNull(type, "type");
        this.classifier = classifier;
    }

    public String getGroupId() {
        return groupId;
    }

    public String getArtifactId() {
        return artifactId;
    }

    public String getVersion() {
        return version;
    }

    public String getType() {
        return type;
    }

    public String getClassifier() {
        return classifier;
    }

    /** Full deduplication key — includes type and classifier. */
    public String fullKey() {
        return groupId + ":" + artifactId + ":" + version + ":" + type + ":" + (classifier != null ? classifier : "");
    }

    /** Reactor-local match key — groupId:artifactId:version only. */
    public String reactorKey() {
        return groupId + ":" + artifactId + ":" + version;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof MavenCoordinate)) return false;
        MavenCoordinate that = (MavenCoordinate) o;
        return Objects.equals(groupId, that.groupId)
                && Objects.equals(artifactId, that.artifactId)
                && Objects.equals(version, that.version)
                && Objects.equals(type, that.type)
                && Objects.equals(classifier, that.classifier);
    }

    @Override
    public int hashCode() {
        return Objects.hash(groupId, artifactId, version, type, classifier);
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder(groupId).append(':').append(artifactId).append(':').append(version);
        if (classifier != null) sb.append(':').append(classifier);
        sb.append(':').append(type);
        return sb.toString();
    }
}
