package io.github.chains_project.maven_lockfile;

import io.github.chains_project.maven_lockfile.graph.DependencyGraph;
import org.apache.maven.plugin.MojoExecutionException;

/**
 * Extension point for augmenting the resolved dependency graph before parent POM and BOM
 * enrichment runs. Implementations mutate the graph directly; they must not trigger separate
 * enrichment passes. {@link LockFileFacade} chains registered augmenters in order and then
 * runs parent/BOM resolution exactly once over the fully augmented graph.
 */
public interface LockfileGraphAugmenter {

    /**
     * Augment {@code graph} by adding, removing, or annotating dependency nodes.
     * Called before parent POM and BOM enrichment. Must not call back into
     * {@link LockFileFacade#generateLockFileFromProject}.
     *
     * @param graph   the mutable dependency graph to augment
     * @param context shared Maven context (project, session, checksum calculator)
     * @throws MojoExecutionException if augmentation cannot complete and the build must fail
     */
    void augment(DependencyGraph graph, AugmenterContext context) throws MojoExecutionException;
}
