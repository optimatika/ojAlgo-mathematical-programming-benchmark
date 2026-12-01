package org.ojalgo.benchmark.convex.mpc;

import org.ojalgo.benchmark.AbstractBenchmark;
import org.ojalgo.benchmark.Contender;
import org.ojalgo.concurrent.Parallelism;

/**
 * qpbenchmark's model predictive control test set, all 64 models (not used for published results). The 4
 * included solvers are:
 * <ul>
 * <li>ojAlgo
 * <li>The best Java (Open Source) alternative: Hipparchus
 * <li>The best Open Source (Native) alternative: Clarabel
 * <li>One more: HiGHS
 * </ul>
 */
public final class BenchmarkMPC extends AbstractMPC {

    public static void main(final String[] args) {

        Configuration configuration = AbstractMPC.newConfiguration(Contender.OJALGO_QP, Contender.HIPPARCHUS, Contender.CLARABEL, Contender.HIGHS);

        configuration.parallelism = Parallelism.ONE;

        AbstractBenchmark.doBenchmark(configuration);
    }

}
