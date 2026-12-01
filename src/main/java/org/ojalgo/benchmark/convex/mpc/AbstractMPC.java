package org.ojalgo.benchmark.convex.mpc;

import java.io.IOException;
import java.math.BigDecimal;

import org.ojalgo.benchmark.AbstractBenchmark;
import org.ojalgo.netio.TextLineReader;

abstract class AbstractMPC extends AbstractBenchmark {

    private static final String RESOURCE_DIR = "optimisation/qpbenchmark-mpc/";

    /** "=opt=" lines are expected values. Anything after a '#' is a comment. */
    private static void loadExpectedValues(final Configuration configuration) {

        try (TextLineReader reader = new TextLineReader(Thread.currentThread().getContextClassLoader().getResourceAsStream(RESOURCE_DIR + "QPBENCHMARK-MPC.solu"))) {

            reader.forEach(line -> {

                int comment = line.indexOf('#');
                String content = (comment >= 0 ? line.substring(0, comment) : line).trim();

                if (!content.isEmpty()) {

                    String[] parts = content.split("\\s+");

                    if (parts.length == 3 && "=opt=".equals(parts[0])) {
                        configuration.values.put(parts[1], new BigDecimal(parts[2]));
                    }
                }
            });

        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    /**
     * All models listed in {@code QPBENCHMARK-MPC.dat}: qpbenchmark's model predictive control test set, as qpsolvers NumPy
     * archives - with the optimal values from {@code QPBENCHMARK-MPC.solu} as expected values.
     */
    static Configuration newConfiguration(final String... solvers) {

        Configuration configuration = new Configuration(solvers);

        configuration.pathPrefix = "/" + RESOURCE_DIR;
        configuration.pathSuffix = ".npz";

        configuration.models.addAll(AbstractBenchmark.readIndex(RESOURCE_DIR + "QPBENCHMARK-MPC.dat"));

        AbstractMPC.loadExpectedValues(configuration);

        return configuration;
    }

}
