package org.ojalgo.benchmark.convex.mpc;

import org.ojalgo.benchmark.AbstractBenchmark;
import org.ojalgo.benchmark.Contender;
import org.ojalgo.benchmark.group.ConfigurationBenchmark;
import org.ojalgo.concurrent.Parallelism;

public final class MPC4oj extends AbstractMPC implements ConfigurationBenchmark {

    public static void main(final String[] args) {

        Configuration configuration = AbstractMPC.newConfiguration(Contender.OJALGO_QP, Contender.OJALGO_QP_ADMM, Contender.OJALGO_QP_ASET_NULLSPACE_DENSE,
                Contender.OJALGO_QP_ASET_NULLSPACE_SPARSE, Contender.OJALGO_QP_ASET_PLAIN_DENSE, Contender.OJALGO_QP_ASET_PLAIN_SPARSE);

        configuration.parallelism = Parallelism.THREE;

        AbstractBenchmark.doBenchmark(configuration);
    }

}
