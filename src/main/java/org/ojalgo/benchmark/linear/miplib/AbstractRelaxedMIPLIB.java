/*
 * Copyright 1997-2026 Optimatika
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in
 * all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */
package org.ojalgo.benchmark.linear.miplib;

import java.io.IOException;
import java.math.BigDecimal;

import org.ojalgo.benchmark.AbstractBenchmark;
import org.ojalgo.netio.TextLineReader;

/**
 * The MIPLIB models as LP models: their relaxations, with every variable's integer property removed.
 */
abstract class AbstractRelaxedMIPLIB extends AbstractBenchmark {

    private static final String RESOURCE_DIR = "optimisation/MIPLIB/";
    /**
     * The optimal values of the relaxations, next to {@code miplib.solu} in the {@code optimisation-models}
     * artifact - see the file's header for where the values come from.
     */
    private static final String SOLU = "miplib_lp.solu";

    /**
     * "=opt=" lines are expected values, "=inf=", "=unbd=" and "=unkn=" lines remove the model. Anything
     * after a '#' is a comment.
     */
    private static void loadExpectedValues(final Configuration configuration) {

        try (TextLineReader reader = new TextLineReader(Thread.currentThread().getContextClassLoader().getResourceAsStream(RESOURCE_DIR + SOLU))) {

            reader.forEach(line -> {

                int comment = line.indexOf('#');
                String content = (comment >= 0 ? line.substring(0, comment) : line).trim();

                if (!content.isEmpty()) {

                    String[] parts = content.split("\\s+");

                    if (parts.length == 3 && "=opt=".equals(parts[0])) {
                        configuration.values.put(parts[1], new BigDecimal(parts[2]));
                    } else if (parts.length == 2 && ("=inf=".equals(parts[0]) || "=unbd=".equals(parts[0]) || "=unkn=".equals(parts[0]))) {
                        configuration.models.remove(parts[1]);
                    }
                }
            });

        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    /**
     * All models listed in {@code MIPLIB.dat}, relaxed, except those {@code miplib_lp.solu} says have an
     * infeasible or unbounded relaxation, or no known value, with the values from {@code miplib_lp.solu} as
     * expected values.
     */
    static Configuration newConfiguration(final String... solvers) {

        Configuration configuration = new Configuration(solvers);

        configuration.pathPrefix = "/" + RESOURCE_DIR;
        configuration.pathSuffix = ".mps";
        configuration.relax = true;

        configuration.models.addAll(AbstractBenchmark.readIndex(RESOURCE_DIR + "MIPLIB.dat"));

        AbstractRelaxedMIPLIB.loadExpectedValues(configuration);

        return configuration;
    }

}
