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

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import org.ojalgo.benchmark.AbstractBenchmark;
import org.ojalgo.netio.TextLineReader;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.Optimisation;

/**
 * The MiniZinc collection: mostly constraint programming problems, compiled to FlatZinc with MiniZinc's
 * linear library – so MIP models. The models are named {@code <category>/<name>}, as in {@code MINIZINC.dat},
 * and the name starts with the problem it is an instance of: {@code <problem>__<instance>}.
 * <p>
 * A satisfaction problem has no objective (and no optimisation sense) – solving one means finding a
 * solution, any solution, and its objective function value is 0.
 * <p>
 * Also how a model/solver outcome is scored, by the tuning experiments here: a model that is solved costs its
 * solve time, one with a solution that is not proven optimal costs between 1 and 2 times the time limit –
 * depending on its gap to the reference value in {@code MINIZINC.solu} – and one without a solution costs 2
 * times the time limit. A score is the shifted geometric mean of costs. Lower is better.
 */
abstract class AbstractMiniZinc extends AbstractBenchmark {

    /**
     * What there is to know about a model without reading it: its category (the folder it is in), the problem
     * it is an instance of, and the reference result from {@code MINIZINC.solu} – the status and, for an
     * optimisation model with a solution, the objective function value.
     *
     * @param status optimal, feasible (a solution, not proven optimal), solved (a solution to a satisfaction
     *        problem), unsat or unknown. From HiGHS with a 30 s time limit, then the MiniZinc Challenge's proven
     *        optima where CP-SAT or SCIP confirmed them, so feasible and unknown only mean that nothing has
     *        got further yet.
     */
    record ModelInfo(String category, String problem, String status, BigDecimal value) {

        /**
         * The reference solver proved a solution optimal, or found a solution to a satisfaction problem
         */
        boolean isSolvedByReference() {
            return OPTIMAL.equals(status) || SOLVED.equals(status);
        }

    }

    /**
     * The easy set: the models with no more than 1k variables and constraints that SCIP, HiGHS and one more
     * (CP-SAT or CPLEX) all solve within the benchmark's 5 min time limit. 136 models, 67 problems, from all
     * categories but synthetic.
     * <p>
     * The set is decided on with {@link MiniZincNativeSolvers} – and CPLEX for the models within its limits
     * that CP-SAT does not solve.
     */
    static final Set<String> EASY_SET = Set.of("assignment-location/city-position__city-4-04", "assignment-location/city-position__city-5-05",
            "assignment-location/city-position__city-5-06", "assignment-location/city-position__city-7-04", "assignment-location/fast-food__ff32",
            "assignment-location/fast-food__ff86", "assignment-location/hrc__exp1-0-10", "assignment-location/mapping__mesh2x2_1",
            "assignment-location/mapping__mesh3x3_2", "assignment-location/mapping__ring_2", "assignment-location/photo__photo1",
            "assignment-location/photo__photo2", "assignment-location/radiation__01", "configuration/java-auto-gen__plusexample_6",
            "design/bibd__06_03_02", "design/costas-array__4", "design/costas-array__6", "design/debruijn_binary__02_03", "design/ghoulomb__3-3-3",
            "design/ghoulomb__3-4-6", "design/golfers__golfers_2_2_3", "design/golomb__03", "design/golomb__05", "design/langford__l_2_03",
            "design/langford__l_2_12", "design/p1f__4", "design/schur_numbers__10-3", "design/schur_numbers__5-3", "design/schur_numbers__7-3",
            "design/still_life2__still_life_5", "design/still_life2__still_life_6", "design/still_life2__still_life_7", "design/still_life__2x4",
            "design/still_life__3x8", "design/still_life__4x4", "design/triangular__n10", "graph/grid-colouring__5_6", "graph/maximum-dag__15_05",
            "graph/maximum-dag__25_01", "graph/maximum-dag__25_04", "graph/maximum-dag__25_06", "graph/maximum-dag__31_02",
            "graph/sugiyama__g3_7_7_7", "other/nfc__12_2_10", "other/nfc__12_2_5", "other/nfc__18_3_5", "other/nfc__24_4_10",
            "other/nfc__bockmayr_12hr", "other/parity-learning__44_22_5.2", "other/parity-learning__44_22_5.3",
            "packing-cutting/2DBinPacking__class_1_Class1_20_4", "packing-cutting/2DBinPacking__class_7_Class7_20_9",
            "packing-cutting/cutstock__small_test0", "packing-cutting/cutstock__type13_TEST1", "packing-cutting/freepizza__pizza6",
            "packing-cutting/market_split__s3-01", "packing-cutting/multi-knapsack__mknap1-6", "packing-cutting/multi-knapsack__mknap2-10",
            "packing-cutting/multi-knapsack__mknap2-2", "packing-cutting/multi-knapsack__mknap2-31", "packing-cutting/multi-knapsack__mknap2-32",
            "packing-cutting/rectangle-packing__data_square_rpp03_false", "packing-cutting/rectangle-packing__data_square_rpp03_true",
            "packing-cutting/template_design__catfood_2", "puzzle/QCP__qcp-10-67-0_ext", "puzzle/alpha__alpha", "puzzle/amaze__amaze",
            "puzzle/areas__3_3_3", "puzzle/areas__5_5_9", "puzzle/fillomino__01", "puzzle/kakuro__kakuro_6_6_easy", "puzzle/kakuro__kakuro_6_6_hard",
            "puzzle/kakuro__kakuro_6_6_super", "puzzle/kakuro__kakuro_8_8_hard", "puzzle/kakuro__kakuro_8_8_super", "puzzle/knights__08_04",
            "puzzle/knights__08_10", "puzzle/knights__08_12", "puzzle/latin-squares__03", "puzzle/latin-squares__07", "puzzle/magicseq__005",
            "puzzle/magicseq__010", "puzzle/magicseq__020", "puzzle/magicseq__030", "puzzle/nmseq__020", "puzzle/nonogram__non_micro",
            "puzzle/quasigroup7__05", "puzzle/queens__004", "puzzle/queens__008", "puzzle/tents__tents_1", "puzzle/tents__tents_2",
            "puzzle/tents__tents_3", "rostering-timetabling/bacp__bacp-14", "rostering-timetabling/bacp__bacp-27",
            "rostering-timetabling/bacp__bacp-28", "rostering-timetabling/bacp__bacp-4", "rostering-timetabling/bacp__bacp-9",
            "rostering-timetabling/bus_scheduling__t1", "rostering-timetabling/curriculum__curriculum_10",
            "rostering-timetabling/curriculum__curriculum_8", "rostering-timetabling/gbac__toy-gbac", "rostering-timetabling/league__model10-3-4",
            "rostering-timetabling/nsp__test", "rostering-timetabling/on-call-rostering__4s-10d", "rostering-timetabling/on-call-rostering__4s-23d",
            "routing/prize-collecting__15-3-5-1", "routing/shortest_path__00", "routing/shortest_path__01", "routing/shortest_path__02",
            "routing/shortest_path__08", "routing/tpp__tpp_3_3_20_1", "routing/trucking__01", "routing/trucking__05", "routing/trucking__12",
            "routing/trucking__14", "routing/trucking_hl__trucking_hl_1", "routing/trucking_hl__trucking_hl_2", "routing/trucking_hl__trucking_hl_3",
            "routing/trucking_hl__trucking_hl_4", "routing/trucking_hl__trucking_hl_5", "routing/vrp__P-n16-k8.vrp", "scheduling/filters__ar_1_2",
            "scheduling/filters__fir_1_1", "scheduling/jobshop2__la03", "scheduling/jobshop2__la04", "scheduling/jobshop2__mt06",
            "scheduling/jobshop__jobshop_vw3x3", "scheduling/rcpsp__data_ksd15_d_j3034_5",
            "scheduling/stochastic-fjsp__fjsp-a1-s4_fjsp-t8-j2-m3-a1_det", "scheduling/stochastic-fjsp__fjsp-a1-s5_fjsp-t8-j2-m3-a1_det",
            "scheduling/stochastic-fjsp__fjsp-a1-s6_fjsp-t8-j2-m3-a1_det", "sequencing/cars__cars1", "sequencing/carseq__test_car_test_1",
            "sequencing/open_stacks__tiny", "sequencing/talent_scheduling__easy_concert", "sequencing/talent_scheduling__easy_small");

    /**
     * ms
     */
    static final double SHIFT = 1_000.0;

    private static final String OPTIMAL = "optimal";
    private static final String RESOURCE_DIR = "optimisation/minizinc/";

    /**
     * Read once – MIN, MAX or (satisfaction) absent
     */
    private static final Map<String, Optional<Optimisation.Sense>> SENSES = new ConcurrentHashMap<>();

    private static final String SOLVED = "solved";
    private static final String UNKNOWN = "unknown";
    private static final String UNSAT = "unsat";

    /**
     * The categories there are – the folders of the collection, such as "scheduling"
     */
    static Set<String> categories() {
        Set<String> retVal = new TreeSet<>();
        for (String model : AbstractBenchmark.readIndex(RESOURCE_DIR + "MINIZINC.dat")) {
            retVal.add(model.substring(0, model.indexOf('/')));
        }
        return retVal;
    }

    /**
     * Cost, ms, of an outcome – see the class documentation
     */
    static double cost(final Outcome outcome, final BigDecimal reference, final Optimisation.Sense sense, final long maxWaitTime) {

        if (outcome == null || !outcome.solved() && Double.isNaN(outcome.value())) {
            return 2.0 * maxWaitTime;
        }

        if (outcome.solved()) {
            return outcome.time();
        }

        if (reference == null || sense == null) {
            // A solution, but nothing to compare it with
            return 1.5 * maxWaitTime;
        }

        double ref = reference.doubleValue();
        double gap = sense == Optimisation.Sense.MAX ? ref - outcome.value() : outcome.value() - ref;
        gap = Math.max(0.0, gap) / Math.max(1.0, Math.abs(ref));

        return maxWaitTime * (1.0 + gap / (1.0 + gap));
    }

    /**
     * The costs of these outcomes, by model
     *
     * @param references The best value known for each model, see {@link #referenceValues()}
     */
    static Map<String, Double> costs(final Map<String, Outcome> outcomes, final Collection<String> models, final Map<String, BigDecimal> references,
            final long maxWaitTime) {
        Map<String, Double> retVal = new TreeMap<>();
        for (String model : models) {
            Outcome outcome = outcomes != null ? outcomes.get(model) : null;
            retVal.put(model, AbstractMiniZinc.cost(outcome, references.get(model), AbstractMiniZinc.sense(model), maxWaitTime));
        }
        return retVal;
    }

    /**
     * How many models solved, and how many with a solution, of these
     */
    static String describe(final Map<String, Outcome> outcomes, final Collection<String> models) {
        int solved = 0;
        int solution = 0;
        for (String model : models) {
            Outcome outcome = outcomes != null ? outcomes.get(model) : null;
            if (outcome != null && outcome.solved()) {
                solved++;
            }
            if (outcome != null && (outcome.solved() || !Double.isNaN(outcome.value()))) {
                solution++;
            }
        }
        return solved + " solved, " + solution + " with a solution";
    }

    /**
     * Keeps only the models whose info satisfies the predicate. Models without info are dropped.
     */
    static void filter(final Configuration configuration, final Predicate<ModelInfo> predicate) {
        Map<String, ModelInfo> info = AbstractMiniZinc.getModelInfo();
        configuration.models.removeIf(model -> !info.containsKey(model) || !predicate.test(info.get(model)));
    }

    /**
     * A score, ms, in seconds
     */
    static String format(final double score) {
        return String.format("%.3f s", score / 1_000.0);
    }

    /**
     * The info of every model listed in {@code MINIZINC.dat}, by model
     */
    static Map<String, ModelInfo> getModelInfo() {

        Map<String, String[]> references = new HashMap<>();

        try (TextLineReader reader = new TextLineReader(Thread.currentThread().getContextClassLoader().getResourceAsStream(RESOURCE_DIR + "MINIZINC.solu"))) {
            reader.forEach(line -> {
                String[] parts = line.trim().split("\\s+");
                if (parts.length >= 2 && !parts[0].startsWith("#")) {
                    references.put(parts[0], parts);
                }
            });
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }

        Map<String, ModelInfo> retVal = new TreeMap<>();

        for (String model : AbstractBenchmark.readIndex(RESOURCE_DIR + "MINIZINC.dat")) {

            String category = model.substring(0, model.indexOf('/'));
            String name = model.substring(model.indexOf('/') + 1);
            String problem = name.contains("__") ? name.substring(0, name.indexOf("__")) : name;

            String[] reference = references.get(name);
            String status = reference != null ? reference[1] : UNKNOWN;
            BigDecimal value = reference != null && reference.length >= 3 ? new BigDecimal(reference[2]) : null;

            retVal.put(model, new ModelInfo(category, problem, status, value));
        }

        return retVal;
    }

    /**
     * The models where at least one of these has a solution
     */
    static Set<String> informative(final Collection<String> models, final Collection<Map<String, Double>> costs, final long maxWaitTime) {
        Set<String> retVal = new TreeSet<>();
        for (String model : models) {
            for (Map<String, Double> cost : costs) {
                if (cost.get(model) < 2.0 * maxWaitTime) {
                    retVal.add(model);
                }
            }
        }
        return retVal;
    }

    /**
     * All models listed in {@code MINIZINC.dat}, except those {@code MINIZINC.solu} says are infeasible
     * (unsat), with the optimal values from {@code MINIZINC.solu} as expected values – and 0 for the
     * satisfaction problems it has a solution to. The collection only has models with at most 10k variables
     * and constraints – the usual size limit.
     */
    static Configuration newConfiguration(final String... solvers) {

        Configuration configuration = new Configuration(solvers);

        configuration.pathPrefix = "/" + RESOURCE_DIR;
        configuration.pathSuffix = ".fzn";

        configuration.models.addAll(AbstractBenchmark.readIndex(RESOURCE_DIR + "MINIZINC.dat"));

        for (Map.Entry<String, ModelInfo> entry : AbstractMiniZinc.getModelInfo().entrySet()) {
            ModelInfo info = entry.getValue();
            if (UNSAT.equals(info.status())) {
                configuration.models.remove(entry.getKey());
            } else if (OPTIMAL.equals(info.status()) && info.value() != null) {
                configuration.values.put(entry.getKey(), info.value());
            } else if (SOLVED.equals(info.status())) {
                configuration.values.put(entry.getKey(), BigDecimal.ZERO);
            }
        }

        return configuration;
    }

    /**
     * The best objective function value known for each optimisation model – optimal or not – by model
     */
    static Map<String, BigDecimal> referenceValues() {
        Map<String, BigDecimal> retVal = new HashMap<>();
        for (Map.Entry<String, ModelInfo> entry : AbstractMiniZinc.getModelInfo().entrySet()) {
            if (entry.getValue().value() != null) {
                retVal.put(entry.getKey(), entry.getValue().value());
            }
        }
        return retVal;
    }

    /**
     * Keeps only the models of these categories – all of them if there are none – and labels the run with
     * the categories, so that each category run has output files of its own.
     */
    static void retainCategories(final Configuration configuration, final String... categories) {

        if (categories.length == 0) {
            return;
        }

        Set<String> known = AbstractMiniZinc.categories();
        List<String> selected = List.of(categories);
        for (String category : selected) {
            if (!known.contains(category)) {
                throw new IllegalArgumentException("Unknown category '" + category + "' – there are " + known);
            }
        }

        AbstractMiniZinc.filter(configuration, info -> selected.contains(info.category()));
        configuration.label = String.join("+", selected);
    }

    /**
     * Runs the benchmark, and returns the outcomes by solver and then model
     */
    static Map<String, Map<String, Outcome>> run(final Configuration configuration) {
        Map<String, Map<String, Outcome>> retVal = new TreeMap<>();
        AbstractBenchmark.doBenchmark(configuration).forEach((pair, outcome) -> retVal.computeIfAbsent(pair.solver, k -> new TreeMap<>()).put(pair.model, outcome));
        return retVal;
    }

    /**
     * Shifted geometric mean of the costs, ms, of these models
     */
    static double score(final Map<String, Double> costs, final Collection<String> models) {
        if (models.isEmpty()) {
            return Double.NaN;
        }
        double sum = 0.0;
        for (String model : models) {
            sum += Math.log(costs.get(model) + SHIFT);
        }
        return Math.exp(sum / models.size()) - SHIFT;
    }

    /**
     * MIN or MAX, as the model says – null for a satisfaction problem (or a model that cannot be read)
     */
    static Optimisation.Sense sense(final String model) {
        return SENSES.computeIfAbsent(model, m -> Optional.ofNullable(AbstractMiniZinc.readSense(m))).orElse(null);
    }

    private static Optimisation.Sense readSense(final String model) {
        try (InputStream input = Thread.currentThread().getContextClassLoader().getResourceAsStream(RESOURCE_DIR + model + ".fzn")) {
            return ExpressionsBasedModel.parse(input, ExpressionsBasedModel.FileFormat.FZN).getOptimisationSense();
        } catch (IOException | RuntimeException cause) {
            return null;
        }
    }

}
