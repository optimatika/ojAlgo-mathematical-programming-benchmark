package org.ojalgo.benchmark.convex.mpc;

import org.ojalgo.benchmark.AbstractBenchmark;
import org.ojalgo.benchmark.Contender;
import org.ojalgo.benchmark.group.EvaluationBenchmark;
import org.ojalgo.concurrent.Parallelism;

public final class EvaluateMPC extends AbstractMPC implements EvaluationBenchmark {

    public static void main(final String[] args) {

        Configuration configuration = AbstractMPC.newConfiguration(Contender.OJALGO_QP, Contender.HIPPARCHUS, Contender.CPLEX, Contender.CLARABEL,
                Contender.OSQP, Contender.HIGHS);

        configuration.parallelism = Parallelism.THREE;

        AbstractBenchmark.doBenchmark(configuration);
    }

}
