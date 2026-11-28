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
import java.io.Writer;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.ojalgo.benchmark.AbstractBenchmark;
import org.ojalgo.netio.TextLineReader;
import org.ojalgo.optimisation.Optimisation;

/**
 * The MIPLIB models as LP models: their relaxations, with every variable's integer property removed.
 */
abstract class AbstractRelaxedMIPLIB extends AbstractBenchmark {

    private static final String RESOURCE_DIR = "optimisation/MIPLIB/";
    /**
     * The optimal values of the relaxations. Part of this project, not of the {@code optimisation-models}
     * artifact - see the file's header for where the values come from.
     */
    private static final String SOLU = "miplib_lp.solu";

    private static String describe(final String solver, final Outcome outcome) {
        if (outcome == null) {
            return solver + " -";
        } else if (Double.isFinite(outcome.value())) {
            return solver + " " + outcome.state() + " " + outcome.value();
        } else {
            return solver + " " + outcome.state();
        }
    }

    /**
     * Within 1e-6 relative, or 1e-9 absolute - two zeros returned as tiny numbers of different size agree.
     */
    private static boolean isSame(final double value1, final double value2) {
        return Math.abs(value1 - value2) <= Math.max(1E-9, 1E-6 * Math.max(Math.abs(value1), Math.abs(value2)));
    }

    /**
     * "=opt=" lines are expected values, "=inf=" and "=unbd=" lines remove the model. Anything after a '#' is
     * a comment.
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
                    } else if (parts.length == 2 && ("=inf=".equals(parts[0]) || "=unbd=".equals(parts[0]))) {
                        configuration.models.remove(parts[1]);
                    }
                }
            });

        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    private static String toLine(final String model, final String solver1, final Outcome outcome1, final String solver2, final Outcome outcome2) {

        if (outcome1 != null && outcome2 != null) {

            Optimisation.State state1 = outcome1.state();
            Optimisation.State state2 = outcome2.state();
            double value1 = outcome1.value();
            double value2 = outcome2.value();

            if (state1.isOptimal() && state2.isOptimal() && Double.isFinite(value1) && Double.isFinite(value2)
                    && AbstractRelaxedMIPLIB.isSame(value1, value2)) {
                return String.format(Locale.ENGLISH, "=opt=\t%s\t%.10E\t# computed", model, value1);
            }
            if (state1 == Optimisation.State.INFEASIBLE && state2 == Optimisation.State.INFEASIBLE) {
                return "=inf=\t" + model + "\t# computed";
            }
            if (state1 == Optimisation.State.UNBOUNDED && state2 == Optimisation.State.UNBOUNDED) {
                return "=unbd=\t" + model + "\t# computed";
            }
        }

        return "# " + model + "\t" + AbstractRelaxedMIPLIB.describe(solver1, outcome1) + "\t" + AbstractRelaxedMIPLIB.describe(solver2, outcome2);
    }

    /**
     * All models listed in {@code MIPLIB.dat}, relaxed, except those {@code miplib_lp.solu} says have an
     * infeasible or unbounded relaxation, with the values from {@code miplib_lp.solu} as expected values.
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

    /**
     * Writes a line, in the format of {@code miplib_lp.solu}, for each model in the results that is not in
     * {@code published} - the models without an expected value when the run started. The two solvers decide:
     * "=opt=" with the first one's value when both are optimal and their values agree to 1e-6 relative,
     * "=inf=" or "=unbd=" when both say so. Anything else is a comment with what each of them returned.
     */
    static void writeComputed(final Map<ModelSolverPair, Outcome> outcomes, final Set<String> published, final String solver1, final String solver2,
            final String fileName) {

        Set<String> models = new TreeSet<>();
        for (ModelSolverPair pair : outcomes.keySet()) {
            if (!published.contains(pair.model)) {
                models.add(pair.model);
            }
        }

        try (Writer writer = Files.newBufferedWriter(Path.of(OUTPUT_DIR, fileName))) {
            for (String model : models) {
                Outcome outcome1 = outcomes.get(new ModelSolverPair(model, solver1));
                Outcome outcome2 = outcomes.get(new ModelSolverPair(model, solver2));
                writer.write(AbstractRelaxedMIPLIB.toLine(model, solver1, outcome1, solver2, outcome2));
                writer.write('\n');
            }
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

}
