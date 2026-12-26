/**
 * 
 */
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

import java.util.*;

/**
 * The context is the only thing that holds the current state
 * of planner and the only thing that gets copied
 * 
 * @author pavelg
 */
public class PlanningContext {

    private Set<Var> knownVars = new LinkedHashSet<Var>();
    private Set<Var> foundVars = new LinkedHashSet<Var>();
    private Map<Rel, Set<Var>> availableRelsWithUnknownInputs = new LinkedHashMap<Rel, Set<Var>>();
    private Set<Var> allGoals = new LinkedHashSet<Var>();
    private Set<Var> remainingGoals = new LinkedHashSet<Var>();
    /** Inputs of the subtask this is the body of, and of the subtasks around it */
    private Set<Var> subtaskInputs = new HashSet<Var>();
    /** Steps made outside this body whose results can be used in it */
    private List<PlanningResult> outerSteps = new ArrayList<PlanningResult>();
    
    boolean isRelReadyToUse(Rel rel) {
        return availableRelsWithUnknownInputs.get( rel ).size() == 0;
    }

    void removeUnknownInput( Rel rel, Var var ) {
        getRelInputsSet(rel).remove( var );
    }

    void addUnknownInputs( Rel rel, Collection<Var> vars ) {
        Set<Var> unknownInputs = getRelInputsSet(rel);
        for (Var var : vars) {
            if( !var.getField().isConstant() ) {
                unknownInputs.add( var );
            }
        }
    }
    
    boolean isAvailableRel(Rel rel) {
        return availableRelsWithUnknownInputs.containsKey( rel );
    }
    
    void removeRel(Rel rel) {
        availableRelsWithUnknownInputs.remove( rel );
    }
    
    /**
     * @return the availableRels
     */
    public Set<Rel> getAvailableRels() {
        return availableRelsWithUnknownInputs.keySet();
    }

    Set<Var> getKnownVars() {
        return knownVars;
    }

    Set<Var> getFoundVars() {
        return foundVars;
    }

    public void addGoals(Collection<Var> goals) {
        allGoals.addAll( goals );
        remainingGoals.addAll( goals );
    }
    
    /**
     * @return the allGoals
     */
    public Set<Var> getAllGoals() {
        return allGoals;
    }

    /**
     * @return the remainingGoals
     */
    public Set<Var> getRemainingGoals() {
        return remainingGoals;
    }
    
    Set<Var> getSubtaskInputs() {
        return subtaskInputs;
    }
    
    @Override
    public String toString() {
        return ("Known: " + knownVars + "\n Targets:" + allGoals );
    }
    
    /**
     * Creates the context for the body of a subtask
     * 
     * @param inputs unfolded inputs of the subtask
     * @param algorithm steps made in this context
     */
    PlanningContext enterSubtask( Set<Var> inputs, EvaluationAlgorithm algorithm ) {
        PlanningContext body = getCopy();
        body.outerSteps.addAll( algorithm );
        body.forgetValuesComputedFrom( inputs );
        body.subtaskInputs.addAll( inputs );
        body.knownVars.addAll( inputs );
        body.foundVars.addAll( inputs );
        return body;
    }
    
    /**
     * The inputs of a subtask get new values on each call. Makes unknown what was
     * computed from their values outside, and the relations that read them available.
     */
    private void forgetValuesComputedFrom( Set<Var> inputs ) {
        Set<Var> changed = new LinkedHashSet<Var>( inputs );
        for ( Iterator<PlanningResult> steps = outerSteps.iterator(); steps.hasNext(); ) {
            PlanningResult step = steps.next();
            Set<Var> read = step.getVarsRead();
            if ( !Collections.disjoint( read, changed )
                    // a body that computes an input does not compute it when it is given
                    || !Collections.disjoint( step.getVarsComputedInBodies(), inputs ) ) {
                Set<Var> outputs = new LinkedHashSet<Var>();
                CodeGenerator.unfoldVarsToSet( step.getRel().getOutputs(), outputs );
                // a value that the step only updates cannot be computed again by it
                outputs.removeAll( read );
                // inputs of the enclosing subtasks come from their callers, not from this step
                outputs.removeAll( subtaskInputs );
                changed.addAll( outputs );
                // the relation becomes available again
                addUnknownInputs( step.getRel(), Collections.<Var>emptySet() );
                steps.remove();
            }
        }
        // an alias changes with its elements, also if it was computed as a whole
        for ( Var var : foundVars ) {
            if ( var.getField().isAlias() ) {
                Set<Var> elements = new HashSet<Var>();
                CodeGenerator.unfoldVarsToSet( var.getChildVars(), elements );
                if ( !Collections.disjoint( elements, changed ) ) {
                    changed.add( var );
                }
            }
        }
        
        knownVars.removeAll( changed );
        foundVars.removeAll( changed );
        for ( Var var : changed ) {
            for ( Rel rel : var.getRels() ) {
                // subtasks and goals are not relations to plan with
                if ( rel.getType() != RelType.TYPE_SUBTASK && rel.getType() != RelType.TYPE_UNIMPLEMENTED ) {
                    addUnknownInputs( rel, Collections.singleton( var ) );
                }
            }
        }
    }
    
    //copies the context skipping goals
    PlanningContext getCopy() {
        PlanningContext newContext = new PlanningContext();
        newContext.foundVars.addAll( foundVars );
        newContext.knownVars.addAll( knownVars );
        for ( Rel rel : availableRelsWithUnknownInputs.keySet() ) {
            newContext.availableRelsWithUnknownInputs.put( rel, 
                    new LinkedHashSet<Var>( availableRelsWithUnknownInputs.get( rel ) ) );
        }
        newContext.outerSteps.addAll( outerSteps );
        newContext.subtaskInputs.addAll( subtaskInputs );
        return newContext;
    }
    
    private Set<Var> getRelInputsSet(Rel rel) {
        Set<Var> unknownInputs;
        if( (unknownInputs = availableRelsWithUnknownInputs.get( rel )) == null) {
            unknownInputs = new LinkedHashSet<Var>();
            availableRelsWithUnknownInputs.put( rel, unknownInputs );
        }
        
        return unknownInputs;
    }
    
}
