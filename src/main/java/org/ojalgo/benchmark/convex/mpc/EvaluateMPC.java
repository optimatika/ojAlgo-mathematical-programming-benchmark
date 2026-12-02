package org.ojalgo.benchmark.convex.mpc;

import org.ojalgo.benchmark.AbstractBenchmark;
import org.ojalgo.benchmark.Contender;
import org.ojalgo.concurrent.Parallelism;

/**
 * As {@link BenchmarkMPC}, but with contenders that can't be used in published results.
 */
public final class EvaluateMPC extends AbstractMPC {

    public static void main(final String[] args) {

        Configuration configuration = AbstractMPC.newConfiguration(Contender.OJALGO_QP, Contender.HIPPARCHUS, Contender.CPLEX, Contender.CLARABEL,
                Contender.OSQP, Contender.HIGHS);

        configuration.parallelism = Parallelism.THREE;

        AbstractBenchmark.doBenchmark(configuration);
    }

}
