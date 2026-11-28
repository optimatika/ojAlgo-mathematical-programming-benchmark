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

import java.util.Map;
import java.util.Set;

import org.ojalgo.benchmark.AbstractBenchmark;
import org.ojalgo.benchmark.Contender;

/**
 * The LP relaxations of the MIPLIB models, up to 10k variables and constraints. The 4 included solvers are:
 * <ul>
 * <li>ojAlgo
 * <li>The best Java (Open Source) alternative: Hipparchus
 * <li>The best Open Source (Native) alternative: HiGHS
 * <li>One more: SCIP
 * </ul>
 * Not (yet) used for published results - it runs with the default number of workers.
 * <p>
 * The models {@code miplib_lp.solu} has no value for are, as usual, checked against a reference solver. After
 * the run they are also listed in {@code BenchmarkRelaxedMIPLIB_<workers>_computed.solu}, next to the other
 * output files, with a value where HiGHS and SCIP agree - lines to add to {@code miplib_lp.solu}.
 */
public final class BenchmarkRelaxedMIPLIB extends AbstractRelaxedMIPLIB {

    public static void main(final String[] args) {

        Configuration configuration = AbstractRelaxedMIPLIB.newConfiguration(Contender.OJALGO_LP, Contender.HIPPARCHUS, Contender.HIGHS, Contender.SCIP);

        Set<String> published = Set.copyOf(configuration.values.keySet());

        Map<ModelSolverPair, Outcome> outcomes = AbstractBenchmark.doBenchmark(configuration);

        String fileName = BenchmarkRelaxedMIPLIB.class.getSimpleName() + "_" + configuration.parallelism.getAsInt() + "_computed.solu";

        AbstractRelaxedMIPLIB.writeComputed(outcomes, published, Contender.HIGHS, Contender.SCIP, fileName);
    }

}
