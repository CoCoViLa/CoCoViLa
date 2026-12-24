package ee.ioc.cs.vsle.synthesize;

/*-
 * #%L
 * CoCoViLa
 * %%
 * Copyright (C) 2003 - 2017 Institute of Cybernetics at Tallinn University of Technology
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * #L%
 */

import java.awt.Component;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;


/**
 * Writes the problem given to the planner, and the plan it made, as JSON, so that
 * a program that shares no code with the planner can check the plan: {@code ssp-check}
 * of <a href="https://github.com/CoCoViLa/ssp-lean">ssp-lean</a>.
 * Attributes and relations are referred to by their positions in the lists. A step
 * has one body, a list of steps, for each subtask of its relation. {@code goals} is
 * what the plan computes, and {@code missed} is the goals the planner did not solve.
 * <p>
 * An alias has no value of its own in a generated program: it stands for its
 * elements. So it is replaced by them, and the relations between an alias and
 * its elements, for which no code is generated, are left out.
 * <p>
 * A value set in a scheme overrides the default of the component: all axioms are
 * at the start of the program, and the last one counts. So an axiom is left out
 * if later ones set all its outputs.
 * <p>
 * An independent subtask is planned in a context of its own, so it becomes a
 * separate problem. {@code independent} of a relation has the positions of these
 * problems. The {@code plan} is null if the main plan does not need it.
 */
final class PlanExport {

    /** The default planner, which also writes the last plan it made as JSON. */
    public static final class Planner implements IPlanner {

        private static volatile String name;
        private static volatile String[] result;

        public static Planner getInstance() {
            return new Planner();
        }

        @Override
        public EvaluationAlgorithm invokePlaning(Problem problem, boolean computeAll) {
            // Read before planning: after a timeout, the next call replaces it.
            String[] result = Planner.result;
            // Planning changes the problem, so it is read before.
            PlanExport export = new PlanExport(name, problem);
            EvaluationAlgorithm plan = DepthFirstPlanner.getInstance().invokePlaning(problem, computeAll);
            result[0] = export.toJson(plan, computeAll);
            return plan;
        }

        @Override
        public String getDescription() {
            return "Default planner with export of plans";
        }

        @Override
        public Component getCustomOptionComponent() {
            return null;
        }
    }

    /**
     * Returns the plan made during {@code synthesis} as JSON, or null if none was made.
     * The planner is a global setting, so this cannot run at the same time as other synthesis.
     */
    static String of(String name, Runnable synthesis) {
        PlannerFactory factory = PlannerFactory.getInstance();
        Class<? extends IPlanner> before = factory.getCurrentPlannerClass();
        Planner.name = name;
        String[] result = new String[1];
        Planner.result = result;
        factory.setCurrentPlannerClass(Planner.class);
        try {
            synthesis.run();
        } finally {
            factory.setCurrentPlannerClass(before);
        }
        return result[0];
    }

    private final String name;
    private final Problem problem;
    private final Map<Var, Integer> attributes = new LinkedHashMap<>();
    private final Map<Rel, Integer> relations = new LinkedHashMap<>();
    private final Map<SubtaskRel, PlanExport> independent;
    private final Set<Var> given = new LinkedHashSet<>();
    private final Set<Var> goals;
    private final Set<Rel> overridden = new LinkedHashSet<>();

    /** Reads a problem that has not been planned yet. */
    PlanExport(String name, Problem problem) {
        this(name, problem, new LinkedHashMap<>());
    }

    private PlanExport(String name, Problem problem, Map<SubtaskRel, PlanExport> independent) {
        this.name = name;
        this.problem = problem;
        this.independent = independent;

        given.addAll(elements(problem.getCurrentContext().getKnownVars()));
        given.addAll(elements(problem.getAssumptions()));
        goals = elements(problem.getCurrentContext().getAllGoals());

        findOverridden();
        Set<Rel> rels = new LinkedHashSet<>(problem.getAxioms());
        rels.addAll(problem.getAllRels());
        rels.addAll(problem.getRelsWithSubtasks());
        for (Rel rel : rels) {
            if (!isLeftOut(rel)) {
                relations.put(rel, relations.size());
            }
            addConstants(rel);
            for (SubtaskRel subtask : rel.getSubtasks()) {
                addConstants(subtask);
                if (subtask.isIndependent() && !independent.containsKey(subtask)) {
                    independent.put(subtask, null); // a context can contain the same subtask
                    independent.put(subtask, new PlanExport(name + ", independent subtask "
                            + subtask.getDeclaration(), subtask.getContext(), independent));
                }
            }
        }
    }

    String toJson(EvaluationAlgorithm plan, boolean computeAll) {
        Map<SubtaskRel, String> subproblems = new LinkedHashMap<>();
        String main = problemJson(plan, computeAll, subproblems);
        List<String> problems = new ArrayList<>();
        for (Map.Entry<SubtaskRel, PlanExport> entry : independent.entrySet()) {
            String used = subproblems.get(entry.getKey());
            problems.add(used != null ? used : entry.getValue().problemJson(null, false, subproblems));
        }
        problems.add(main);
        return "{\"name\":" + string(name) + ",\n\"problems\":[\n" + String.join(",\n", problems) + "\n]}\n";
    }

    private String problemJson(EvaluationAlgorithm plan, boolean computeAll, Map<SubtaskRel, String> subproblems) {
        // What the planner says the plan computes, and the goals it did not reach.
        Set<Var> found = elements(problem.getCurrentContext().getFoundVars());
        // The optimizer removes the outputs of an overridden default from the found variables.
        for (PlanningResult step : plan == null ? new EvaluationAlgorithm() : plan) {
            found.addAll(elements(step.getRel().getOutputs()));
        }
        Set<Var> computed = new LinkedHashSet<>(computeAll ? found : goals);
        computed.retainAll(found);
        computed.removeAll(given);
        Set<Var> missed = new LinkedHashSet<>(goals);
        missed.removeAll(found);
        String rest = ",\n\"relations\":" + lines(relations.keySet().stream().map(this::relation).collect(Collectors.toList()))
                + ",\n\"given\":" + ids(given)
                + ",\n\"goals\":" + computed.stream().map(this::id).sorted()
                        .map(String::valueOf).collect(Collectors.joining(",", "[", "]"))
                + ",\n\"missed\":" + ids(missed)
                + ",\n\"plan\":" + (plan == null ? "null" : lines(steps(plan, subproblems))) + "}";
        // Last, as all the attributes have their numbers now.
        return "{\"name\":" + string(name) + ",\n\"attributes\":" + lines(attributes.keySet().stream()
                .map(v -> string(v.getFullName())).collect(Collectors.toList())) + rest;
    }

    private String relation(Rel rel) {
        String method = rel.getMethod() == null ? rel.getDeclaration() : rel.getMethod();
        List<SubtaskRel> positions = new ArrayList<>(independent.keySet());
        return "{\"method\":" + string(rel.getParent().getFullName() + ": " + method)
                + ",\"inputs\":" + ids(elements(rel.getInputs()))
                + ",\"outputs\":" + ids(elements(rel.getOutputs()))
                + ",\"subtasks\":[" + rel.getSubtasks().stream().filter(s -> !s.isIndependent())
                .map(s -> "{\"inputs\":" + ids(elements(s.getInputs()))
                        + ",\"outputs\":" + ids(elements(s.getOutputs())) + "}")
                .collect(Collectors.joining(",")) + "],\"independent\":[" + rel.getSubtasks().stream()
                .filter(SubtaskRel::isIndependent).map(s -> Integer.toString(positions.indexOf(s)))
                .collect(Collectors.joining(",")) + "]}";
    }

    private List<String> steps(EvaluationAlgorithm plan, Map<SubtaskRel, String> subproblems) {
        List<String> steps = new ArrayList<>();
        for (PlanningResult result : plan) {
            Rel rel = result.getRel();
            if (isLeftOut(rel)) {
                continue;
            }
            Integer relation = relations.get(rel);
            if (relation == null) {
                throw new IllegalStateException("Not in the problem: " + rel.getDeclaration());
            }
            List<String> bodies = new ArrayList<>();
            for (SubtaskRel subtask : rel.getSubtasks()) {
                EvaluationAlgorithm body = result.getSubtaskAlgorithm(subtask);
                if (body == null) {
                    throw new IllegalStateException("No algorithm for the subtask " + subtask.getDeclaration());
                }
                if (!subtask.isIndependent()) {
                    bodies.add("[" + String.join(",", steps(body, subproblems)) + "]");
                } else if (!subproblems.containsKey(subtask)) {
                    subproblems.put(subtask, null);
                    subproblems.put(subtask, independent.get(subtask).problemJson(body, false, subproblems));
                }
            }
            steps.add("{\"relation\":" + relation + ",\"bodies\":[" + String.join(",", bodies) + "]}");
        }
        return steps;
    }

    /** The variables with aliases replaced by their elements. An alias without elements is kept. */
    private static Set<Var> elements(Collection<Var> vars) {
        Set<Var> result = new LinkedHashSet<>();
        for (Var var : vars) {
            if (var.getField().isAlias() && !var.getChildVars().isEmpty()) {
                result.addAll(elements(var.getChildVars()));
            } else {
                result.add(var);
            }
        }
        return result;
    }

    private void findOverridden() {
        List<Rel> axioms = new ArrayList<>(problem.getAxioms());
        Collections.reverse(axioms);
        Set<Var> assumptions = elements(problem.getAssumptions());
        Set<Var> setLater = new LinkedHashSet<>();
        for (Rel axiom : axioms) {
            Set<Var> outputs = elements(axiom.getOutputs());
            if (assumptions.containsAll(outputs)) {
                continue; // the planner does not use it
            }
            if (setLater.containsAll(outputs)) {
                overridden.add(axiom);
            }
            setLater.addAll(outputs);
        }
    }

    private boolean isLeftOut(Rel rel) {
        return overridden.contains(rel) || rel.getType() == RelType.TYPE_ALIAS
                && elements(rel.getInputs()).containsAll(elements(rel.getOutputs()));
    }

    /** The planner takes constants as known. */
    private void addConstants(Rel rel) {
        for (Var var : elements(rel.getInputs())) {
            if (var.getField().isConstant()) {
                given.add(var);
            }
        }
    }

    private int id(Var var) {
        attributes.putIfAbsent(var, attributes.size());
        return attributes.get(var);
    }

    private String ids(Collection<Var> vars) {
        return vars.stream().map(v -> Integer.toString(id(v))).collect(Collectors.joining(",", "[", "]"));
    }

    private static String lines(List<String> values) {
        return values.isEmpty() ? "[]" : "[\n" + String.join(",\n", values) + "\n]";
    }

    private static String string(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') {
                sb.append('\\').append(c);
            } else if (c < ' ') {
                sb.append(String.format("\\u%04x", (int) c));
            } else {
                sb.append(c);
            }
        }
        return sb.append('"').toString();
    }
}
