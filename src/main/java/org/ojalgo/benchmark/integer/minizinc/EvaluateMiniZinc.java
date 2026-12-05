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
package org.ojalgo.benchmark.integer.minizinc;

import org.ojalgo.benchmark.AbstractBenchmark;
import org.ojalgo.benchmark.Contender;
import org.ojalgo.concurrent.Parallelism;

/**
 * The MiniZinc {@link AbstractMiniZinc#EASY_SET}. The 4 included solvers are:
 * <ul>
 * <li>ojAlgo
 * <li>The best Java (Open Source) alternative: Choco
 * <li>The best Open Source (Native) alternative: CP-SAT
 * <li>One more: SCIP
 * </ul>
 */
public final class EvaluateMiniZinc extends AbstractMiniZinc {

    public static void main(final String[] args) {

        Configuration configuration = AbstractMiniZinc.newConfiguration(Contender.OJALGO_MIP, Contender.CHOCO, Contender.CPSAT, Contender.SCIP,
                Contender.CPLEX);

        configuration.models.retainAll(EASY_SET);
        configuration.maxProbSize = 1_000;

        configuration.parallelism = Parallelism.TWO;

        AbstractBenchmark.doBenchmark(configuration);
    }

}
