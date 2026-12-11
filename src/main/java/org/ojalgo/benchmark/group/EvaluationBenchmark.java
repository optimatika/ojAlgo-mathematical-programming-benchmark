package org.ojalgo.benchmark.group;

/**
 * Commonly used rather than {@link PublishedBenchmark}. Compared to that:
 * <ul>
 * <li>Removed solvers that are simply too slow – the best Java alternative may still not be good enough.
 * <li>Maybe add some interesting solver that cannot be included in published results.
 * <li>Run multiple parallel workers to speed up getting results
 * </ul>
 */
public interface EvaluationBenchmark {

}
