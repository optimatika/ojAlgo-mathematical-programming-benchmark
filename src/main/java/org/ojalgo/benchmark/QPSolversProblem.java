package org.ojalgo.benchmark;

import java.io.InputStream;
import java.util.Map;

import org.ojalgo.matrix.store.PhysicalStore;
import org.ojalgo.matrix.store.R064Store;
import org.ojalgo.netio.NumPy;
import org.ojalgo.optimisation.Expression;
import org.ojalgo.optimisation.ExpressionsBasedModel;

/**
 * A QP in the layout qpsolvers saves as a NumPy {@code .npz} archive (qpbenchmark's test sets):
 *
 * <pre>
 * minimise    ½ xᵀ P x + qᵀ x
 * subject to  G x ≤ h
 *             A x = b
 *             lb ≤ x ≤ ub
 * </pre>
 *
 * The entries are P, q, G, h, A, b, lb and ub. Any of them but P and q may be absent ({@code None}). Infinite
 * bounds mean no bound. The variables are named X0, X1..., the inequality constraints G0, G1... and the
 * equality constraints A0, A1...
 */
public abstract class QPSolversProblem {

    /**
     * Reads the archive and builds the model.
     */
    public static ExpressionsBasedModel parse(final InputStream input) {
        return QPSolversProblem.toModel(NumPy.parseNPZ(input, R064Store.FACTORY));
    }

    public static ExpressionsBasedModel toModel(final Map<String, PhysicalStore<Double>> entries) {

        PhysicalStore<Double> mtrxP = entries.get("P");
        PhysicalStore<Double> mtrxQ = entries.get("q");
        PhysicalStore<Double> mtrxG = entries.get("G");
        PhysicalStore<Double> mtrxH = entries.get("h");
        PhysicalStore<Double> mtrxA = entries.get("A");
        PhysicalStore<Double> mtrxB = entries.get("b");
        PhysicalStore<Double> mtrxLB = entries.get("lb");
        PhysicalStore<Double> mtrxUB = entries.get("ub");

        if (mtrxP == null) {
            throw new IllegalArgumentException("No P!");
        }

        int nbVars = mtrxP.getColDim();

        ExpressionsBasedModel model = new ExpressionsBasedModel();

        for (int j = 0; j < nbVars; j++) {
            model.newVariable("X" + j);
        }

        if (mtrxLB != null) {
            for (int j = 0; j < nbVars; j++) {
                double value = mtrxLB.doubleValue(j);
                if (Double.isFinite(value)) {
                    model.getVariable(j).lower(value);
                }
            }
        }
        if (mtrxUB != null) {
            for (int j = 0; j < nbVars; j++) {
                double value = mtrxUB.doubleValue(j);
                if (Double.isFinite(value)) {
                    model.getVariable(j).upper(value);
                }
            }
        }

        Expression objective = model.getObjective();
        for (int i = 0; i < nbVars; i++) {
            for (int j = 0; j < nbVars; j++) {
                double value = mtrxP.doubleValue(i, j);
                if (value != 0.0) {
                    objective.set(i, j, 0.5 * value);
                }
            }
        }
        if (mtrxQ != null) {
            for (int j = 0; j < nbVars; j++) {
                double value = mtrxQ.doubleValue(j);
                if (value != 0.0) {
                    objective.set(j, value);
                }
            }
        }

        if (mtrxG != null) {
            for (int i = 0; i < mtrxG.getRowDim(); i++) {
                double value = mtrxH.doubleValue(i);
                if (Double.isFinite(value)) {
                    QPSolversProblem.newRow(model, "G" + i, mtrxG, i).upper(value);
                }
            }
        }

        if (mtrxA != null) {
            for (int i = 0; i < mtrxA.getRowDim(); i++) {
                QPSolversProblem.newRow(model, "A" + i, mtrxA, i).level(mtrxB.doubleValue(i));
            }
        }

        return model;
    }

    private static Expression newRow(final ExpressionsBasedModel model, final String name, final PhysicalStore<Double> matrix, final int row) {
        Expression retVal = model.newExpression(name);
        for (int j = 0; j < matrix.getColDim(); j++) {
            double value = matrix.doubleValue(row, j);
            if (value != 0.0) {
                retVal.set(j, value);
            }
        }
        return retVal;
    }

}
