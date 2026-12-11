package org.ojalgo.benchmark.convex.mpc;

import org.ojalgo.benchmark.AbstractBenchmark;
import org.ojalgo.benchmark.Contender;
import org.ojalgo.benchmark.group.PublishedBenchmark;
import org.ojalgo.concurrent.Parallelism;

public final class BenchmarkMPC extends AbstractMPC implements PublishedBenchmark {

    public static void main(final String[] args) {

        Configuration configuration = AbstractMPC.newConfiguration(Contender.OJALGO_QP, Contender.HIPPARCHUS, Contender.CLARABEL, Contender.HIGHS);

        configuration.parallelism = Parallelism.ONE;

        AbstractBenchmark.doBenchmark(configuration);
    }

}
