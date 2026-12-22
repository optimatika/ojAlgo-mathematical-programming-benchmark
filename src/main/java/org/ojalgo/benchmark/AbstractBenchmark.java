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

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.Reader;
import java.io.Writer;
import java.math.BigDecimal;
import java.math.MathContext;
import java.nio.CharBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.ojalgo.OjAlgoUtils;
import org.ojalgo.benchmark.ForkedTask.ReturnValue;
import org.ojalgo.concurrent.ExternalProcessExecutor;
import org.ojalgo.concurrent.Parallelism;
import org.ojalgo.concurrent.ParallelismSupplier;
import org.ojalgo.concurrent.ProcessOptions;
import org.ojalgo.concurrent.ProcessingService;
import org.ojalgo.machine.Hardware;
import org.ojalgo.netio.ASCII;
import org.ojalgo.netio.BasicLogger;
import org.ojalgo.netio.TextLineReader;
import org.ojalgo.netio.TextLineWriter;
import org.ojalgo.netio.TextLineWriter.CSVLineBuilder;
import org.ojalgo.optimisation.ExpressionsBasedModel;
import org.ojalgo.optimisation.Optimisation;
import org.ojalgo.optimisation.Optimisation.Result;
import org.ojalgo.optimisation.Optimisation.State;
import org.ojalgo.random.SampleSet;
import org.ojalgo.type.CalendarDateDuration;
import org.ojalgo.type.CalendarDateUnit;
import org.ojalgo.type.Stopwatch;
import org.ojalgo.type.Stopwatch.TimedResult;
import org.ojalgo.type.context.NumberContext;

public abstract class AbstractBenchmark {

    public static final class Configuration {

        /**
         * Distinguishes the output files of different runs of the same benchmark class - different solver
         * builds, different size ranges... The files are named after the class whose main method ran the
         * benchmark, then this label (if any), then the number of workers and the number of threads per
         * worker.
         */
        public String label = null;
        /**
         * Absolute paths to the native libraries to use, keyed by contender name. Anything not listed here is
         * resolved the usual way - whatever the integration's own loader finds installed.
         * <p>
         * The library is loaded in the worker JVM before the integration initialises, and both the HiGHS and
         * SCIP loaders check for an already-loaded library before searching, so that is the one they bind to.
         * <p>
         * One build per solver per run. Worker JVMs are reused, and a library, once loaded, stays loaded - so
         * two builds of the same solver cannot be told apart within a single run. Compare builds by running
         * again with a different path and a different {@link #label}.
         * <p>
         * The libraries must be built for the machine the benchmark runs on - a Linux {@code .so} out of a
         * Docker image will not load on macOS.
         */
        public final Map<String, String> libraries = new HashMap<>();
        /**
         * How many times, at most, to measure each model/solver pair.
         * <p>
         * Set to 1 and each pair is solved exactly once - enough to answer whether the solver manages the
         * model at all, which for MIP is the interesting question. Above 1 the forked task repeats within its
         * own budget on every pass, until its last three times agree, and reports the middle one. The pair is
         * done once the last three passes agree the same way, and its time is the middle one of those.
         * <p>
         * At 1 the reported time is a single sample, and how warm it is depends on what the worker JVM ran
         * before. Worker JVMs are reused across pairs and only restarted after a timeout or failure, so the
         * first solve with a given solver in a worker includes class loading, JIT warm-up, native library
         * loading and environment creation, while later ones don't. On models that solve in milliseconds that
         * difference dominates, so read those times as "it worked", not as measurements, and don't compare
         * them against a longer run.
         */
        public int maxIterations = 20;
        /**
         * Models with more variables, or more constraints, than this are left out. Checked on the parsed
         * model.
         */
        public int maxProbSize = 10_000;
        /**
         * ms
         */
        public long maxWaitTime = 1_000L * 60L * 5L;
        /**
         * Models with fewer variables than this are left out. Checked on the parsed model.
         */
        public int minProbSize = 1;
        /**
         * The models to consider. The factory of each model set fills it with the full set, and it is then
         * narrowed - normally by filtering on properties from the set's metadata, where there is any, but it
         * can also be replaced by, or intersected with, an explicit list. What is left is filtered on size,
         * {@link #minProbSize} and {@link #maxProbSize}, when the benchmark starts.
         */
        public final Set<String> models = new TreeSet<>();
        /**
         * The number of worker JVMs solving concurrently. Published results always use a single worker - more
         * only to get results faster.
         */
        public ParallelismSupplier parallelism = Parallelism.SIX;
        public String pathPrefix;
        public String pathSuffix;
        /**
         * Solve the LP relaxations rather than the models themselves: every variable's integer property is
         * removed as soon as a model is parsed, before it is simplified. The bounds are kept.
         */
        public boolean relax = false;
        public final String[] solvers;
        /**
         * The number of threads each worker may use, or null to divide all the machine's threads equally
         * between the {@link #parallelism} workers. Set it to use fewer threads than there are - with
         * {@link #parallelism} workers there are this many times that many in all.
         * <p>
         * The number is passed to the solvers as their parallelism - as it always is - and, when set here,
         * also to the worker JVMs as {@code -XX:ActiveProcessorCount}. That way the JVM's own thread pools,
         * and solvers that size themselves from the processor count rather than from the options, keep to it
         * too. Native solvers don't see the JVM setting - they only have the options.
         * <p>
         * The number of threads per worker actually used - set here or divided - is part of the output files'
         * names.
         */
        public ParallelismSupplier threadsPerWorker = null;
        /**
         * Expected (optimal) objective values, keyed by model name - from the model set's metadata, where
         * there is any. A model without one is solved once with a reference solver before the benchmark
         * starts, and that value is used instead - see
         * {@link AbstractBenchmark#referenceSolver(ExpressionsBasedModel)}. Not when {@link #maxIterations}
         * is 1 - that is only to test which solvers can solve which models. A model that still has no
         * expected value is only checked to be OPTIMAL and feasible.
         */
        public final Map<String, BigDecimal> values = new HashMap<>();

        public Configuration(final String... solvers) {
            super();
            this.solvers = solvers;
        }

        public String path(final String modelName) {
            return pathPrefix + modelName + pathSuffix;
        }

    }

    public static final class ModelSolverPair implements Comparable<ModelSolverPair> {

        public final String model;
        public final String solver;

        public ModelSolverPair(final String m, final String s) {
            super();
            model = m;
            solver = s;
        }

        @Override
        public int compareTo(final ModelSolverPair other) {
            int mod = model.compareTo(other.model);
            if (mod == 0) {
                return solver.compareTo(other.solver);
            }
            return mod;
        }

        @Override
        public boolean equals(final Object obj) {
            if (this == obj) {
                return true;
            }
            if (!(obj instanceof ModelSolverPair other)) {
                return false;
            }
            if (model == null) {
                if (other.model != null) {
                    return false;
                }
            } else if (!model.equals(other.model)) {
                return false;
            }
            if (solver == null) {
                if (other.solver != null) {
                    return false;
                }
            } else if (!solver.equals(other.solver)) {
                return false;
            }
            return true;
        }

        @Override
        public int hashCode() {
            final int prime = 31;
            int result = 1;
            result = prime * result + (model == null ? 0 : model.hashCode());
            return prime * result + (solver == null ? 0 : solver.hashCode());
        }

        @Override
        public String toString() {
            StringBuilder builder = new StringBuilder();
            builder.append("ModelSolverPair [model=");
            builder.append(model);
            builder.append(", solver=");
            builder.append(solver);
            builder.append("]");
            return builder.toString();
        }
    }

    /**
     * How a model/solver pair ended
     *
     * @param state  The state the solver returned – FAILED when it returned nothing (timeout or error)
     * @param value  The objective function value of the solution returned – NaN when there is no (feasible
     *               and valid) solution
     * @param time   ms – NaN when there is no result
     * @param solved Whether the pair counts as solved: optimal, the expected value and a valid solution
     */
    public record Outcome(Optimisation.State state, double value, double time, boolean solved) {

    }

    enum FailReason {
        /**
         * Unexpected error/exception
         */
        FAILED,
        /**
         * Reported a solution that does not satisfy the model's constraints. Distinct from WRONG: the
         * objective value can still agree with the reference while the solution itself is infeasible.
         */
        INVALID,
        /**
         * Hangs or takes too long
         */
        TIMEOUT,
        /**
         * Not always the same results between executions (a variation on WRONG) - that includes solving
         * within the time limit on one pass and timing out on a later one
         */
        UNSTABLE,
        /**
         * Does not match the expected value, or the reference solver - or claims something other than
         * optimal, such as infeasible, unbounded or merely feasible
         */
        WRONG;
    }

    static final class ModelSize {

        public final double density;
        public final int nbExpressions;
        public final int nbVariables;

        ModelSize(final int nbExpressions, final int nbVariables, final double density) {
            super();
            this.nbExpressions = nbExpressions;
            this.nbVariables = nbVariables;
            this.density = density;
        }

    }

    /**
     * Collects the measurements of one model/solver pair. Only the last three times count: measuring is done
     * once they agree - the slowest and the fastest within 10% of the middle one - and the middle one is
     * what's reported. Earlier times are dropped, as they're from before the JVM was warm, or before the CPU
     * had heated up. The middle one rather than the fastest, because for a solver that isn't deterministic -
     * parallel branch-and-bound, anything multi-threaded - the fastest is the luckiest.
     * <p>
     * Used at two levels: within a forked task each solve is one {@link #add(TimedResult)}, and the task
     * returns the middle of its last three. In the main process each forked task is one
     * {@link #add(ForkedTask.ReturnValue)}, and what's reported is the middle of the last three of those.
     * <p>
     * Every result is compared against the first one. Should one disagree - a different state, or a value
     * that differs - the state is downgraded, and stays that way, so the pair can't count as solved.
     */
    static final class ResultsSet {

        private static final int WINDOW = 3;

        /**
         * The average of the last times, ms
         */
        private double myAverage = Double.NaN;
        private boolean myConsistent = true;
        private int myCount = 0;
        /**
         * The last {@link #WINDOW} times, ms, in a ring
         */
        private final double[] myLastTimes = new double[WINDOW];
        private final int myMaxCount;
        /**
         * The middle of the last times, ms
         */
        private double myMedian = Double.NaN;
        private int myNbTimes = 0;
        /**
         * The difference between the slowest and the fastest of the last times, ms
         */
        private double myRange = Double.NaN;
        private Optimisation.Result myResult = null;
        /**
         * The slowest solve of all, not only the last ones, ms
         */
        private double mySlowest = 0D;
        private final double myTimeAccuracy;
        private final NumberContext myValueAccuracy;

        /**
         * No cap on the count - for the forked task, which is bounded by its time budget instead.
         */
        public ResultsSet() {
            this(Integer.MAX_VALUE);
        }

        public ResultsSet(final int maxCount) {
            this(ACCURACY, 0.2, maxCount);
        }

        private ResultsSet(final NumberContext valueAccuracy, final double timeAccuracy, final int maxCount) {
            super();
            myValueAccuracy = valueAccuracy;
            myTimeAccuracy = timeAccuracy;
            myMaxCount = maxCount;
        }

        /**
         * @return The result of that forked task (not the aggregate), or null if it didn't return one.
         */
        public Result add(final ForkedTask.ReturnValue returnValue) {

            if (returnValue == null || returnValue.result == null) {
                this.add(FAILED.result);
                return null;
            }

            Optimisation.Result result = Optimisation.Result.parse(returnValue.result);

            this.add(result, returnValue.time);

            mySlowest = Math.max(mySlowest, returnValue.slowest);

            return result;
        }

        public void add(final TimedResult<Result> another) {

            Objects.requireNonNull(another);

            if (another.result == null || another.duration == null) {
                this.add(FAILED.result);
            } else {
                this.add(another.result, another.duration.convertTo(CalendarDateUnit.MILLIS).measure);
            }
        }

        public int count() {
            return myCount;
        }

        /**
         * True when the last three times agree: the slowest and the fastest within 10% of the middle one.
         * False until there are three.
         */
        public boolean isAgreeing() {

            if (myNbTimes < WINDOW) {
                return false;
            }

            // 0.2 means ±10% of the returned value
            return myRange <= myTimeAccuracy * Math.max(myAverage, myMedian);
        }

        /**
         * False once any result has disagreed with the first one.
         */
        public boolean isConsistent() {
            return myConsistent;
        }

        /**
         * True once no further measurements are wanted - either because the count is spent, or because the
         * last three times agree (see {@link #isAgreeing()}). The count is checked first, so a max of 1 means
         * "one measurement is all we're after".
         */
        public boolean isStable() {
            return myCount >= myMaxCount || this.isAgreeing();
        }

        /**
         * The first result, its state downgraded if a later one disagreed, together with
         * {@link #medianTime()}. {@link AbstractBenchmark#FAILED} if there are no times, null if nothing was
         * added.
         */
        public TimedResult<Result> median() {

            if (myResult == null) {
                return null;
            }

            if (Double.isNaN(myMedian)) {
                return FAILED;
            }

            return new TimedResult<>(myResult, new CalendarDateDuration(myMedian, CalendarDateUnit.MILLIS));
        }

        /**
         * The median of the last three times, ms. Until there are three, it's the median of those there are:
         * with two, their mean, with one, that one. NaN if there are none.
         */
        public double medianTime() {
            return myMedian;
        }

        /**
         * The difference between the slowest and the fastest of the last three times, ms - what
         * {@link #isAgreeing()} compares to the median and the average. Until there are three, it's the range
         * of those there are. NaN if there are none.
         */
        public double rangeTime() {
            return myRange;
        }

        /**
         * The first result, its state downgraded if a later one disagreed.
         */
        public Result result() {
            return myResult;
        }

        /**
         * The slowest solve in any of the forked tasks, ms, 0 if there are none. All the solves count, not
         * only the last three, and not only the medians the forked tasks return.
         */
        public double slowestTime() {
            return mySlowest;
        }

        private void add(final Result result) {
            this.add(result, Double.NaN);
        }

        private void add(final Result result, final double time) {

            myCount++;

            if (myResult == null) {
                myResult = result;
            } else if (myResult.getState() != result.getState()) {
                myResult = myResult.withState(Optimisation.State.INVALID);
                myConsistent = false;
            } else if (myValueAccuracy.isDifferent(myResult.getValue(), result.getValue())) {
                myResult = myResult.withState(Optimisation.State.APPROXIMATE);
                myConsistent = false;
            }

            if (!Double.isNaN(time)) {

                myLastTimes[myNbTimes % WINDOW] = time;
                myNbTimes++;

                SampleSet window = SampleSet.wrap(Arrays.copyOf(myLastTimes, Math.min(myNbTimes, WINDOW)));
                myMedian = window.getMedian();
                myAverage = window.getMean();
                myRange = window.getRange();
            }
        }

    }

    /**
     * Writes everything to the console as well as to a file.
     */
    static final class Tee extends Writer {

        private final PrintStream myConsole;
        private final Writer myFile;

        Tee(final PrintStream console, final String filePath) throws IOException {
            super();
            myConsole = console;
            myFile = Files.newBufferedWriter(Path.of(filePath));
        }

        /**
         * Closes the file, but not the console.
         */
        @Override
        public void close() throws IOException {
            myConsole.flush();
            myFile.close();
        }

        @Override
        public void flush() throws IOException {
            myConsole.flush();
            myFile.flush();
        }

        @Override
        public void write(final char[] buffer, final int offset, final int length) throws IOException {
            myConsole.append(CharBuffer.wrap(buffer, offset, length));
            myFile.write(buffer, offset, length);
        }

    }

    /**
     * The one bar everything is measured against. This is a speed benchmark, so it asks "not completely
     * wrong" rather than asserting accuracy, and the same tolerance suits all three questions:
     * <ul>
     * <li>do repeated solves of a pair agree well enough to trust the timing,
     * <li>does the value match the expected one (or the reference solver),
     * <li>does the returned solution actually satisfy the model's constraints.
     * </ul>
     * Measured on this model set the margins are wide in every direction. Legitimate solves disagree by ~1E-4
     * at worst while genuinely wrong values are off by tens of percent. Residuals differ by two or three
     * orders of magnitude between the dense and sparse stores (1E-10 against 1E-8 on one model, 1E-8 against
     * 1E-5 on another) without either being wrong, while a genuinely infeasible point was off by 1E+4. Note
     * that feasibility is judged per constraint, with the precision applied relative to each limit, so the
     * value has to suit small limits too.
     */
    static final NumberContext ACCURACY = NumberContext.of(4);

    static final TimedResult<Optimisation.Result> FAILED = new TimedResult<>(Optimisation.Result.of(0.0, Optimisation.State.FAILED),
            new CalendarDateDuration(30, CalendarDateUnit.MINUTE).convertTo(CalendarDateUnit.MILLIS));

    /**
     * Where the native solvers are installed - library paths and environment variables for the worker JVMs.
     * See the file itself for the format.
     */
    static final String NATIVE_SOLVERS = "./native-solvers.properties";
    /**
     * Where the results and console logs are written.
     */
    static final String OUTPUT_DIR = "./src/main/resources/";
    /**
     * The width of the console log's columns. Anything longer than WIDTH - 1 is cut. With the times and
     * values rounded (see {@link #toLogTime(double)} and {@link #toLogValue(double)}) only a few unusually
     * long model names are.
     */
    static final int WIDTH = 20;

    /**
     * Runs every one of {@link Configuration#models} that is within the size limits, with every one of
     * {@link Configuration#solvers}. Each model is parsed once, here, to check its size - a model that is
     * missing, or fails to parse, is left out. The index files also list the models that are too large to be
     * shipped (more than 10k variables or constraints), so missing files are only counted.
     * <p>
     * Writes two files to {@link #OUTPUT_DIR}, both named after the class whose main method called this -
     * plus {@link Configuration#label}, the number of workers and the number of threads per worker: the
     * results, {@code *_output.csv}, and everything logged, {@code *_console.log}.
     *
     * @return How every model/solver pair ended
     */
    public static Map<ModelSolverPair, Outcome> doBenchmark(final Configuration configuration) {

        Class<?> benchmark = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE).getCallerClass();

        int workers = configuration.parallelism.getAsInt();
        int threadsPerWorker = AbstractBenchmark.threadsPerWorker(configuration, workers);

        String name = benchmark.getSimpleName() + (configuration.label != null ? "_" + configuration.label : "") + "_" + workers + "_" + threadsPerWorker;

        try (BasicLogger.BasicWriter log = new BasicLogger.BasicWriter(new Tee(System.out, OUTPUT_DIR + name + "_console.log"))) {
            return AbstractBenchmark.doBenchmark(configuration, log, OUTPUT_DIR + name + "_output.csv");
        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }
    }

    private static Map<ModelSolverPair, Outcome> doBenchmark(final Configuration configuration, final BasicLogger log, final String outputPath) {

        ProcessingService masterProcessor = ProcessingService.newInstance("benchmark");
        ExternalProcessExecutor slaveExecutor = ExternalProcessExecutor.newInstance();

        Map<ModelSolverPair, ResultsSet> totResults = new ConcurrentHashMap<>();
        Map<ModelSolverPair, FailReason> totReasons = new ConcurrentHashMap<>();
        Map<String, ModelSize> modDim = new ConcurrentHashMap<>();

        Set<ModelSolverPair> allWork = new HashSet<>();
        Map<String, String> references = new HashMap<>();
        int nbMissing = 0;

        for (String model : configuration.models) {

            String filePath = configuration.path(model);
            String clPath = filePath.startsWith("/") ? filePath.substring(1) : filePath;
            try (InputStream input = Thread.currentThread().getContextClassLoader().getResourceAsStream(clPath)) {

                if (input == null) {
                    nbMissing++;
                    continue;
                }

                ExpressionsBasedModel parsed = AbstractBenchmark.parse(input, clPath);

                if (configuration.relax) {
                    parsed.relax();
                }

                ExpressionsBasedModel.Description description = parsed.describe();

                if (description.nbVariables >= configuration.minProbSize && description.nbVariables <= configuration.maxProbSize
                        && description.countConstraints() <= configuration.maxProbSize) {

                    modDim.put(model, new ModelSize(parsed.countExpressions(), parsed.countVariables(), parsed.density()));

                    for (String solver : configuration.solvers) {
                        allWork.add(new ModelSolverPair(model, solver));
                    }

                    if (configuration.maxIterations > 1 && !configuration.values.containsKey(model)) {
                        references.put(model, AbstractBenchmark.referenceSolver(parsed));
                    }
                }

            } catch (IOException | RuntimeException cause) {
                log.println("Skipping model {} ({})", model, cause.getMessage());
            }
        }

        int workers = configuration.parallelism.getAsInt();
        boolean threadsConfigured = configuration.threadsPerWorker != null;
        int threadsPerWorker = AbstractBenchmark.threadsPerWorker(configuration, workers);

        int iterations = 0;
        Set<ModelSolverPair> iterDone = ConcurrentHashMap.newKeySet();

        ProcessOptions workerOptions = AbstractBenchmark.newWorkerOptions(log, workers, threadsConfigured ? threadsPerWorker : 0);

        log.println();
        log.println("Environment: {}", OjAlgoUtils.ENVIRONMENT);
        log.println("Workers: {}, threads per worker: {}{}, max heap per worker: {}", workers, threadsPerWorker, threadsConfigured ? " (configured)" : "",
                workerOptions.xmx);
        log.println("Models: {} of {} within size limits ({} not shipped), solvers: {}", modDim.size(), configuration.models.size(), nbMissing,
                configuration.solvers.length);

        log.println();

        if (!references.isEmpty()) {

            log.println();
            log.println("Reference values for {} models without an expected value {}", references.size(), Instant.now());
            // Status is Reference, or why there is none: the solver's state, INVALID, TIMEOUT or FAILED
            log.columns(WIDTH, "Model", "Solver", "Status", "Value");
            log.println("--------------------------------------------------------------------------------");

            Map<String, BigDecimal> referenceValues = new ConcurrentHashMap<>();

            masterProcessor.process(references.keySet(), configuration.parallelism, model -> AbstractBenchmark.doOneReference(configuration, log, slaveExecutor,
                    workerOptions, threadsPerWorker, model, references.get(model), referenceValues));

            configuration.values.putAll(referenceValues);
        }

        do {

            iterations++;
            iterDone.clear();

            log.println();
            log.println("Iteration {} with {} model/solver pairs remaining {}", iterations, allWork.size(), Instant.now());
            // Time is this pass's own, Median and Range are over the last three passes. Failed rows have the
            // reason as their Status, the time and the value when there is a result, and what went wrong where
            // the median and range would be - they are meaningless once a pair has failed.
            log.columns(WIDTH, "Model", "Solver", "Status", "Time", "Median", "Range", "Value");
            log.println(
                    "--------------------------------------------------------------------------------------------------------------------------------------------");

            masterProcessor.process(allWork, configuration.parallelism, modelSolverPair -> AbstractBenchmark.doOnePair(configuration, log, slaveExecutor,
                    workerOptions, totResults, totReasons, modDim, iterDone, threadsPerWorker, modelSolverPair));

            allWork.removeAll(iterDone);

        } while (allWork.size() > 0);

        Map<ModelSolverPair, ResultsSet> sortedResults = new TreeMap<>(totResults);
        Map<ModelSolverPair, Outcome> retVal = new TreeMap<>();

        try (TextLineWriter writer = TextLineWriter.of(outputPath)) {

            CSVLineBuilder csv = writer.newCSVLineBuilder(ASCII.HT);

            csv.line("Model", "Solver", "Time", "nbVars", "nbExpr", "density");

            Map<String, int[]> tally = new TreeMap<>();

            log.println();
            log.println("Final Results");
            // Failed rows have the reason as their Status, and no time
            log.columns(WIDTH, "Model", "Solver", "Status", "Time");
            log.println("================================================================================");
            for (Entry<ModelSolverPair, ResultsSet> entry : sortedResults.entrySet()) {

                ModelSolverPair work = entry.getKey();
                TimedResult<Result> result = entry.getValue().median();

                String model = work.model;
                String name = AbstractBenchmark.toLogName(model);
                String solver = work.solver;

                State state = result.result.getState();
                double value = result.result.getValue();
                CalendarDateDuration duration = result.duration;
                ModelSize dimensions = modDim.get(model);
                int nbVars = dimensions != null ? dimensions.nbVariables : 0;
                int nbExpr = dimensions != null ? dimensions.nbExpressions : 0;
                double density = dimensions != null ? dimensions.density : Double.NaN;

                BigDecimal expectedValue = configuration.values.get(model);

                boolean solved;
                FailReason reason;
                if (expectedValue != null) {
                    solved = state.isOptimal() && !ACCURACY.isDifferent(expectedValue.doubleValue(), value);
                    reason = totReasons.getOrDefault(work, FailReason.WRONG);
                } else {
                    solved = state.isOptimal();
                    reason = totReasons.getOrDefault(work, FailReason.TIMEOUT);
                }

                // A point that does not satisfy the constraints is not a solve, whatever its objective value
                // says. Both tests above look only at the value, so this has to be applied separately.
                solved &= totReasons.get(work) != FailReason.INVALID;

                int[] counts = tally.computeIfAbsent(solver, k -> new int[2]);
                counts[1]++;

                boolean usable = state.isFeasible() && totReasons.get(work) != FailReason.INVALID;
                double time = state == Optimisation.State.FAILED ? Double.NaN : duration.convertTo(CalendarDateUnit.MILLIS).measure;
                retVal.put(work, new Outcome(state, usable ? value : Double.NaN, time, solved));

                if (solved) {
                    counts[0]++;
                    log.columns(WIDTH, name, solver, state, AbstractBenchmark.toLogTime(duration.convertTo(CalendarDateUnit.MILLIS).measure));
                    csv.line(model, solver, duration.toDurationInNanos(), nbVars, nbExpr, density);
                } else {
                    log.columns(WIDTH, name, solver, reason);
                    csv.line(model, solver, "", nbVars, nbExpr, density);
                }
            }

            log.println();
            log.println("Models Solved");
            log.columns(WIDTH, "Solver", "Solved / Total", "Share");
            log.println("============================================================");
            for (Entry<String, int[]> entry : tally.entrySet()) {
                int[] counts = entry.getValue();
                log.columns(WIDTH, entry.getKey(), counts[0] + " / " + counts[1], Math.round(100.0 * counts[0] / counts[1]) + "%");
            }

        } catch (IOException cause) {
            throw new RuntimeException(cause);
        }

        return retVal;
    }

    private static double round(final double value, final int digits) {
        if (!Double.isFinite(value) || value == 0.0) {
            return value;
        }
        return new BigDecimal(value).round(new MathContext(digits)).doubleValue();
    }

    /**
     * {@link Configuration#threadsPerWorker} if set, otherwise all the machine's threads divided between
     * the workers (rounded up).
     */
    private static int threadsPerWorker(final Configuration configuration, final int workers) {
        if (configuration.threadsPerWorker != null) {
            return Math.max(1, configuration.threadsPerWorker.getAsInt());
        }
        return Parallelism.THREADS.divideBy(workers).getAsInt();
    }

    /**
     * The model names listed in a model set's index file, such as {@code NETLIB.dat} - one per line, blank
     * lines and lines starting with '#' ignored.
     */
    protected static List<String> readIndex(final String resource) {

        List<String> retVal = new ArrayList<>();

        try (TextLineReader reader = new TextLineReader(Thread.currentThread().getContextClassLoader().getResourceAsStream(resource))) {

            reader.forEach(line -> {
                String name = line.trim();
                if (!name.isEmpty() && !name.startsWith("#")) {
                    retVal.add(name);
                }
            });

        } catch (IOException cause) {
            BasicLogger.debug("Problem reading list of models {}!", resource);
            throw new RuntimeException(cause);
        }

        return retVal;
    }

    static void doOnePair(final Configuration configuration, final BasicLogger log, final ExternalProcessExecutor executor, final ProcessOptions workerOptions,
            final Map<ModelSolverPair, ResultsSet> totResults, final Map<ModelSolverPair, FailReason> totReasons, final Map<String, ModelSize> modDim,
            final Set<ModelSolverPair> iterDone, final int threadsPerWorker, final ModelSolverPair modelSolverPair) {

        String path = configuration.path(modelSolverPair.model);
        String name = AbstractBenchmark.toLogName(modelSolverPair.model);

        BigDecimal expectedValue = configuration.values.get(modelSolverPair.model);

        // One solve is all a capability test needs. When stabilising, though, the fork should use the
        // whole budget every time - it has already paid for the JVM, the class loading and the parsing,
        // and each repeat feeds the same measurement.
        int maxSolves = configuration.maxIterations <= 1 ? 1 : 0;

        // Capability is decided on the first pass; later passes only refine the timing.
        ResultsSet earlierPasses = totResults.get(modelSolverPair);
        boolean firstPass = earlierPasses == null;
        double slowestTime = firstPass ? 0D : earlierPasses.slowestTime();

        Future<ForkedTask.ReturnValue> future = null;
        try {

            future = executor.execute(ForkedTask.DESCRIPTOR, workerOptions, path, modelSolverPair.solver, configuration.maxWaitTime, threadsPerWorker,
                    maxSolves, slowestTime, configuration.libraries.getOrDefault(modelSolverPair.solver, ""), firstPass, configuration.relax);

            ReturnValue subResults = future.get(configuration.maxWaitTime, TimeUnit.MILLISECONDS);

            modDim.computeIfAbsent(modelSolverPair.model, k -> new ModelSize(subResults.nbExpressions, subResults.nbVariables, subResults.density));

            ResultsSet mainResults = totResults.computeIfAbsent(modelSolverPair, k -> new ResultsSet(configuration.maxIterations));

            if (subResults.result != null) {

                // Have a result

                Result latest = mainResults.add(subResults);

                if (!subResults.consistent || !mainResults.isConsistent()) {

                    // Repeated solves, within this pass or across passes, didn't agree
                    log.columns(WIDTH, name, modelSolverPair.solver, FailReason.UNSTABLE, AbstractBenchmark.toLogTime(subResults.time), "solves disagree", "",
                            AbstractBenchmark.toLogValue(latest.getValue()));
                    totReasons.put(modelSolverPair, FailReason.UNSTABLE);
                    iterDone.add(modelSolverPair);

                } else if (!latest.getState().isOptimal()) {

                    // Consistently not optimal - infeasible, unbounded, only feasible... A solution that does not
                    // satisfy the constraints is INVALID also when it is not claimed optimal
                    FailReason reason;
                    if (latest.getState() == Optimisation.State.FAILED) {
                        reason = FailReason.FAILED;
                    } else if (latest.getState().isFeasible() && !subResults.valid) {
                        reason = FailReason.INVALID;
                    } else {
                        reason = FailReason.WRONG;
                    }
                    log.columns(WIDTH, name, modelSolverPair.solver, reason, AbstractBenchmark.toLogTime(subResults.time), latest.getState(), "",
                            AbstractBenchmark.toLogValue(latest.getValue()));
                    totReasons.put(modelSolverPair, reason);
                    iterDone.add(modelSolverPair);

                } else if (expectedValue != null && ACCURACY.isDifferent(expectedValue.doubleValue(), latest.getValue())) {

                    log.columns(WIDTH, name, modelSolverPair.solver, FailReason.WRONG, AbstractBenchmark.toLogTime(subResults.time),
                            "!= " + AbstractBenchmark.toLogValue(expectedValue.doubleValue()), "", AbstractBenchmark.toLogValue(latest.getValue()));
                    totReasons.put(modelSolverPair, FailReason.WRONG);
                    iterDone.add(modelSolverPair);

                } else if (!subResults.valid) {

                    // The value agrees - otherwise it would be WRONG
                    log.columns(WIDTH, name, modelSolverPair.solver, FailReason.INVALID, AbstractBenchmark.toLogTime(subResults.time), "solution infeasible",
                            "", AbstractBenchmark.toLogValue(latest.getValue()));
                    totReasons.put(modelSolverPair, FailReason.INVALID);
                    iterDone.add(modelSolverPair);

                } else {

                    // Report every pass, whether or not the pair is done with, so progress can be followed: this
                    // pass's own time, then the median and the range of the last three passes - the two that
                    // decide whether the times are stable. The median is what's reported in the end.
                    boolean stable = mainResults.isStable();

                    // Solved - another pass is needed. Stable - the times agree, done. Capped - out of passes, the
                    // times never agreed, but the median is reported anyway. With only one pass to make (a
                    // capability test) that one is not capped, just solved.
                    String what;
                    if (mainResults.isAgreeing()) {
                        what = "Stable";
                    } else if (stable && mainResults.count() > 1) {
                        what = "Capped";
                    } else {
                        what = "Solved";
                    }

                    log.columns(WIDTH, name, modelSolverPair.solver, what, AbstractBenchmark.toLogTime(subResults.time),
                            AbstractBenchmark.toLogTime(mainResults.medianTime()), AbstractBenchmark.toLogTime(mainResults.rangeTime()),
                            AbstractBenchmark.toLogValue(mainResults.result().getValue()));

                    if (stable) {
                        iterDone.add(modelSolverPair);
                    }
                }

            } else {

                // No result, timeout

                mainResults.add(FAILED);

                log.columns(WIDTH, name, modelSolverPair.solver, FailReason.TIMEOUT);
                totReasons.put(modelSolverPair, FailReason.TIMEOUT);
                iterDone.add(modelSolverPair);
            }

        } catch (TimeoutException timeout) {

            if (future != null) {
                try {
                    future.cancel(true);
                } catch (Exception ignore) {
                    // ignore
                }
            }

            ResultsSet mainResults = totResults.computeIfAbsent(modelSolverPair, k -> new ResultsSet(configuration.maxIterations));
            mainResults.add(FAILED);

            // The fork returns before the deadline whenever it has a measurement, so a timeout means a single
            // solve took too long. On the first pass that's a plain timeout. On a later pass the same solve has
            // already finished in time, so its times vary too much to be measured.
            FailReason reason = firstPass ? FailReason.TIMEOUT : FailReason.UNSTABLE;

            log.columns(WIDTH, name, modelSolverPair.solver, reason);
            totReasons.put(modelSolverPair, reason);
            iterDone.add(modelSolverPair);

        } catch (Exception cause) {

            if (future != null) {
                try {
                    future.cancel(true);
                } catch (Exception ignore) {
                    // ignore
                }
            }

            log.println(cause, "Error working with {}!", modelSolverPair);

            ResultsSet mainResults = totResults.computeIfAbsent(modelSolverPair, k -> new ResultsSet(configuration.maxIterations));
            mainResults.add(FAILED);

            log.columns(WIDTH, name, modelSolverPair.solver, FailReason.FAILED);
            totReasons.put(modelSolverPair, FailReason.FAILED);
            iterDone.add(modelSolverPair);
        }
    }

    /**
     * Solves the model once with the reference solver, and records its value as the expected one - provided
     * it is optimal and the solution feasible.
     */
    static void doOneReference(final Configuration configuration, final BasicLogger log, final ExternalProcessExecutor executor,
            final ProcessOptions workerOptions, final int threadsPerWorker, final String model, final String solver,
            final Map<String, BigDecimal> referenceValues) {

        String name = AbstractBenchmark.toLogName(model);

        Future<ForkedTask.ReturnValue> future = null;
        try {

            future = executor.execute(ForkedTask.DESCRIPTOR, workerOptions, configuration.path(model), solver, configuration.maxWaitTime, threadsPerWorker, 1,
                    0D, configuration.libraries.getOrDefault(solver, ""), true, configuration.relax);

            ReturnValue returnValue = future.get(configuration.maxWaitTime, TimeUnit.MILLISECONDS);

            Result result = returnValue.result != null ? Optimisation.Result.parse(returnValue.result) : null;

            if (result != null && result.getState().isOptimal() && returnValue.valid) {
                referenceValues.put(model, BigDecimal.valueOf(result.getValue()));
                log.columns(WIDTH, name, solver, "Reference", AbstractBenchmark.toLogValue(result.getValue()));
            } else if (result != null) {
                // Not optimal, or optimal but the solution doesn't satisfy the constraints
                Object status = result.getState().isOptimal() ? FailReason.INVALID : result.getState();
                log.columns(WIDTH, name, solver, status, AbstractBenchmark.toLogValue(result.getValue()));
            } else {
                log.columns(WIDTH, name, solver, FailReason.FAILED);
            }

        } catch (TimeoutException timeout) {

            if (future != null) {
                try {
                    future.cancel(true);
                } catch (Exception ignore) {
                    // ignore
                }
            }

            log.columns(WIDTH, name, solver, FailReason.TIMEOUT);

        } catch (Exception cause) {

            if (future != null) {
                try {
                    future.cancel(true);
                } catch (Exception ignore) {
                    // ignore
                }
            }

            log.println(cause, "Error working with {}!", model);
            log.columns(WIDTH, name, solver, FailReason.FAILED);
        }
    }

    /**
     * The file format, from the file name ending: LP, FlatZinc, or else MPS (also SIF)
     */
    static ExpressionsBasedModel.FileFormat format(final String path) {
        if (path.endsWith(".lp")) {
            return ExpressionsBasedModel.FileFormat.LP;
        }
        if (path.endsWith(".fzn")) {
            return ExpressionsBasedModel.FileFormat.FZN;
        }
        return ExpressionsBasedModel.FileFormat.MPS;
    }

    static TimedResult<Result> meassure(final ExpressionsBasedModel model, final ExpressionsBasedModel.Integration<?> integration) {
        return Stopwatch.meassure(() -> AbstractBenchmark.solve(model, integration));
    }

    /**
     * The options for the worker JVMs: the library paths and environment variables from
     * {@link #NATIVE_SOLVERS}, native access enabled, and a max heap. The main JVM's own java.library.path is
     * kept, after the configured directories. The main JVM itself needs none of this - only the workers load
     * solvers.
     * <p>
     * Left to the default, each worker may grow its heap to a quarter of the RAM, however many workers there
     * are - so 4 or more may together claim all of it, or more. Instead three quarters of the RAM is shared
     * equally between the workers, whatever their number, but no worker gets more than that quarter. The rest
     * is for the OS, the main JVM and the native solvers' own memory.
     * <p>
     * With a positive number of processors, the workers' JVMs see that many and no more
     * ({@code -XX:ActiveProcessorCount}) - see {@link Configuration#threadsPerWorker}. Otherwise they see
     * them all.
     */
    static ProcessOptions newWorkerOptions(final BasicLogger log, final int workers, final int processors) {

        Properties settings = new Properties();

        Path file = Path.of(NATIVE_SOLVERS);
        if (Files.exists(file)) {
            try (Reader reader = Files.newBufferedReader(file)) {
                settings.load(reader);
            } catch (IOException cause) {
                throw new RuntimeException(cause);
            }
        } else {
            log.println("No {} - native solvers only find what is on the default library path", NATIVE_SOLVERS);
        }

        Set<String> libraryPath = new LinkedHashSet<>();
        Map<String, String> env = new TreeMap<>();

        for (String key : new TreeSet<>(settings.stringPropertyNames())) {

            String value = settings.getProperty(key).trim();

            if (key.endsWith(".library.path")) {
                libraryPath.addAll(Arrays.asList(value.split(File.pathSeparator)));
            } else if (key.contains(".env.")) {
                String name = key.substring(key.indexOf(".env.") + 5);
                env.merge(name, value, (previous, another) -> name.endsWith("PATH") ? previous + File.pathSeparator + another : another);
            } else {
                log.println("Ignoring {} in {}", key, NATIVE_SOLVERS);
            }
        }

        String inherited = System.getProperty("java.library.path");
        if (inherited != null) {
            libraryPath.addAll(Arrays.asList(inherited.split(File.pathSeparator)));
        }
        libraryPath.remove("");

        long memory = Hardware.getMemory();
        long heap = Math.min(memory / 4L, 3L * memory / 4L / Math.max(1, workers));

        ProcessOptions.Builder builder = new ProcessOptions.Builder().enableNativeAccessAllUnnamed(true).xmx((heap >> 20) + "m");

        if (!libraryPath.isEmpty()) {
            builder.systemProperty("java.library.path", String.join(File.pathSeparator, libraryPath));
        }
        env.forEach(builder::env);

        if (processors > 0) {
            builder.addJvmArg("-XX:ActiveProcessorCount=" + processors);
        }

        return builder.build();
    }

    /**
     * Reads a model file: a qpsolvers NumPy archive ({@code .npz}, see {@link QPSolversProblem}), or else one
     * of the file formats {@link ExpressionsBasedModel} reads, chosen by {@link #format(String)}.
     */
    static ExpressionsBasedModel parse(final InputStream input, final String path) {
        if (path.endsWith(".npz")) {
            return QPSolversProblem.parse(input);
        }
        return ExpressionsBasedModel.parse(input, AbstractBenchmark.format(path));
    }

    /**
     * The solver whose value is used as the expected one, for a model that does not have an expected value:
     * CPLEX for models within the limits of its Community Edition - at most 1k variables and 1k constraints.
     * Otherwise SCIP for MIP, Clarabel for QP and HiGHS for LP.
     */
    static String referenceSolver(final ExpressionsBasedModel model) {

        ExpressionsBasedModel.Description description = model.describe();

        if (description.nbVariables <= 1_000 && description.countConstraints() <= 1_000) {
            return Contender.CPLEX;
        } else if (model.isAnyVariableInteger()) {
            return Contender.SCIP;
        } else if (model.isAnyExpressionQuadratic()) {
            return Contender.CLARABEL;
        } else {
            return Contender.HIGHS;
        }
    }

    static Optimisation.Result solve(final ExpressionsBasedModel model, final ExpressionsBasedModel.Integration<?> integration) {

        Optimisation.Result result = null;

        boolean maximisation = model.getOptimisationSense() == Optimisation.Sense.MAX;

        if (maximisation) {
            if (integration != null) {
                result = model.maximise(integration);
            } else {
                result = model.maximise();
            }
        } else {
            if (integration != null) {
                result = model.minimise(integration);
            } else {
                result = model.minimise();
            }
        }

        return result;
    }

    /**
     * A model's name as it's shown in the console log - without the folder it is in, such as a MiniZinc
     * category, that would fill the column. The CSV gets the name as it is.
     */
    static String toLogName(final String model) {
        return model.substring(model.lastIndexOf('/') + 1);
    }

    /**
     * A time, ms, as it's shown in the console log - rounded to 6 significant digits. The CSV gets the time
     * as it is.
     */
    static CalendarDateDuration toLogTime(final double time) {
        return new CalendarDateDuration(AbstractBenchmark.round(time, 6), CalendarDateUnit.MILLIS);
    }

    /**
     * An objective value as it's shown in the console log - rounded to 8 significant digits.
     */
    static double toLogValue(final double value) {
        return AbstractBenchmark.round(value, 8);
    }

}
