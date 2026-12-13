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
package org.ojalgo.benchmark;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.ojalgo.benchmark.integer.FlatZinc;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.integer.IntegerSolver;
import org.ojalgo.optimisation.integer.IntegerStrategy;
import org.ojalgo.optimisation.integer.IntegerStrategy.CutConfiguration;
import org.ojalgo.optimisation.integer.IntegerStrategy.CutType;
import org.ojalgo.optimisation.integer.NodeKey;

/**
 * A configuration of ojAlgo's MIP solver – a set of {@link IntegerStrategy} settings – that is its own
 * contender name, so that experiments can try configurations without registering each one in
 * {@link Contender}. The name is short enough to fit the benchmark log's columns:
 *
 * <pre>
 * MIP-BB-ICKFMG-3-100
 * MIP-BB+DF-ICKFMG-3-100
 * </pre>
 * <ol>
 * <li>The order nodes are processed in: BB (best bound), DF (depth first), BF (breadth first), LD (largest
 * displacement first) or SD (smallest displacement first) – or several joined with '+', such as BB+DF, to run
 * one worker thread per order (sharing the same tree)
 * <li>The cut types used, in the order they are attempted (always the default order), each as the first
 * letter of its {@link CutType#code} – I implied bounds, C clique, K knapsack cover, F flow cover, M mixed
 * integer rounding, G Gomory mixed integer – and a '.' for each type not used. They are all used at the root;
 * at the other nodes only those the default also uses there (not implied bounds), see
 * {@link CutConfiguration#rootTypes} and {@link CutConfiguration#nodeTypes}
 * <li>Separation rounds per node
 * <li>The most cuts one separator may keep per round
 * </ol>
 * Everything else is as {@link IntegerStrategy#DEFAULT}, with the gap tolerance ojAlgo's FlatZinc solver uses
 * ({@link FlatZinc#GAP}). A variant solves with one worker thread in the {@link IntegerSolver} per node order
 * – a single thread with one order, as in the MiniZinc Challenge's single core classes – and stops itself at
 * a time limit, with the best solution it has found, rather than being stopped from outside with nothing.
 */
public record StrategyVariant(String nodes, List<CutType> cuts, int rounds, int maxCuts) {

    public static final StrategyVariant DEFAULT;

    private static final List<CutType> DEFAULT_NODE_TYPES = IntegerStrategy.DEFAULT.getCutConfiguration().nodeTypes;
    private static final List<CutType> DEFAULT_ORDER = IntegerStrategy.DEFAULT.getCutConfiguration().rootTypes;

    private static final Map<String, Comparator<NodeKey>> NODES = Map.of("BB", NodeKey.BEST_BOUND_SEARCH, "DF", NodeKey.DEPTH_FIRST_SEARCH, "BF",
            NodeKey.BREADTH_FIRST_SEARCH, "LD", NodeKey.LARGE_DISPLACEMENT, "SD", NodeKey.SMALL_DISPLACEMENT);

    static final String PREFIX = "MIP-";

    static {
        CutConfiguration cuts = IntegerStrategy.DEFAULT.getCutConfiguration();
        DEFAULT = new StrategyVariant("BB", cuts.rootTypes, cuts.iterations, cuts.getMaxCuts(Integer.MAX_VALUE));
    }

    /**
     * The name as written by {@link #toString()}
     */
    public static StrategyVariant parse(final String name) {

        String[] parts = name.split("-");

        if (!name.startsWith(PREFIX) || parts.length != 5 || parts[2].length() != DEFAULT_ORDER.size()) {
            throw new IllegalArgumentException("Not a strategy variant: " + name);
        }

        List<CutType> cuts = new ArrayList<>();
        for (int i = 0; i < DEFAULT_ORDER.size(); i++) {
            char letter = parts[2].charAt(i);
            if (letter == StrategyVariant.letter(DEFAULT_ORDER.get(i))) {
                cuts.add(DEFAULT_ORDER.get(i));
            } else if (letter != '.') {
                throw new IllegalArgumentException("Not a strategy variant: " + name);
            }
        }

        return new StrategyVariant(parts[1], cuts, Integer.parseInt(parts[3]), Integer.parseInt(parts[4]));
    }

    /**
     * The first letter of its {@link CutType#code}
     */
    private static char letter(final CutType type) {
        return type.code.charAt(0);
    }

    public StrategyVariant {
        for (String order : nodes.split("\\+")) {
            if (!NODES.containsKey(order)) {
                throw new IllegalArgumentException("Unknown node order " + nodes);
            }
        }
        List<CutType> given = cuts;
        cuts = DEFAULT_ORDER.stream().filter(given::contains).toList();
        rounds = Math.max(0, rounds);
        maxCuts = Math.max(1, maxCuts);
    }

    /**
     * Every variant that differs from this one in one setting: another node order, one cut type more or less
     * (or none at all), one round more or less, half or twice as many cuts.
     */
    public List<StrategyVariant> neighbours() {

        List<StrategyVariant> retVal = new ArrayList<>();

        for (String other : List.of("BB", "DF", "LD", "SD")) {
            if (!other.equals(nodes)) {
                retVal.add(new StrategyVariant(other, cuts, rounds, maxCuts));
            }
        }

        if (!cuts.isEmpty()) {
            retVal.add(new StrategyVariant(nodes, List.of(), rounds, maxCuts));
        }
        for (CutType type : DEFAULT_ORDER) {
            List<CutType> changed = new ArrayList<>();
            // With this type toggled
            for (CutType candidate : DEFAULT_ORDER) {
                if (candidate == type ? !cuts.contains(type) : cuts.contains(candidate)) {
                    changed.add(candidate);
                }
            }
            if (!changed.isEmpty()) {
                retVal.add(new StrategyVariant(nodes, changed, rounds, maxCuts));
            }
        }

        if (!cuts.isEmpty()) {
            if (rounds > 1) {
                retVal.add(new StrategyVariant(nodes, cuts, rounds - 1, maxCuts));
            }
            retVal.add(new StrategyVariant(nodes, cuts, rounds + 1, maxCuts));
            if (maxCuts > 10) {
                retVal.add(new StrategyVariant(nodes, cuts, rounds, maxCuts / 2));
            }
            retVal.add(new StrategyVariant(nodes, cuts, rounds, maxCuts * 2));
        }

        retVal.removeIf(this::equals);
        return retVal.stream().distinct().toList();
    }

    /**
     * The node orders, one per worker thread
     */
    public String[] orders() {
        return nodes.split("\\+");
    }

    /**
     * @param timeLimit ms – the solver stops then, and returns the best solution it has found, if any
     */
    public ExpressionsBasedModel.Integration<?> toIntegration(final long timeLimit) {
        IntegerStrategy strategy = this.toStrategy();
        return IntegerSolver.INTEGRATION.withOptionsModifier(opt -> {
            opt.integer(strategy);
            opt.parallelism(this.orders().length);
            opt.time_abort = timeLimit;
            opt.time_suffice = timeLimit;
        });
    }

    @Override
    public String toString() {
        StringBuilder letters = new StringBuilder();
        for (CutType type : DEFAULT_ORDER) {
            letters.append(cuts.contains(type) ? StrategyVariant.letter(type) : '.');
        }
        return PREFIX + nodes + "-" + letters + "-" + rounds + "-" + maxCuts;
    }

    @SuppressWarnings("unchecked")
    public IntegerStrategy toStrategy() {
        CutType[] nodeTypes = cuts.stream().filter(DEFAULT_NODE_TYPES::contains).toArray(CutType[]::new);
        CutConfiguration configuration = IntegerStrategy.DEFAULT.getCutConfiguration().withRootTypes(cuts.toArray(new CutType[cuts.size()]))
                .withNodeTypes(nodeTypes).withIterations(rounds).withMaxCuts(10, 3, maxCuts);
        Comparator<NodeKey>[] definitions = Arrays.stream(this.orders()).map(NODES::get).toArray(Comparator[]::new);
        return IntegerStrategy.DEFAULT.withGapTolerance(FlatZinc.GAP).withPriorityDefinitions(definitions).withCutConfiguration(configuration);
    }

}
