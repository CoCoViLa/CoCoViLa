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
    /** All relations of the problem, shared by all copies of the context */
    private Set<Rel> allRels = new HashSet<Rel>();
    /**
     * The variables, by their numbers, that the value of a found variable depends on.
     * A found variable that is not here depends only on itself. Only problems with
     * subtasks need this.
     */
    private Map<Var, BitSet> dependencies = new HashMap<Var, BitSet>();
    /**
     * Numbers of variables, shared by all copies of the context. The numbers that
     * variables have themselves keep growing with each new problem.
     */
    private Map<Var, Integer> varNumbers = new HashMap<Var, Integer>();
    private boolean hasSubtasks;
    
    void setHasSubtasks() {
        hasSubtasks = true;
    }
    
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
     * Adds variables computed from values that have the given dependencies
     * 
     * @param vars outputs of a relation, with the elements of aliases
     * @param deps see {@link #getDependencies(Collection)}
     */
    void addComputedVars( Collection<Var> vars, BitSet deps ) {
        if ( !hasSubtasks ) {
            foundVars.addAll( vars );
            return;
        }
        for ( Var var : vars ) {
            BitSet varDeps = new BitSet();
            varDeps.set( numberOf( var ) );
            varDeps.or( deps );
            
            if ( !foundVars.add( var ) ) {
                if ( deps.get( numberOf( var ) ) ) {
                    // The new value is computed from the old one, so it cannot be computed
                    // again in a subtask: the first value counts
                    continue;
                }
                // the plan may end up with either of the values
                addDependencies( var, varDeps );
            }
            dependencies.put( var, varDeps );
        }
    }
    
    /**
     * @return numbers of the variables that the values of the given found variables depend on
     */
    BitSet getDependencies( Collection<Var> vars ) {
        BitSet deps = new BitSet();
        if ( !hasSubtasks ) {
            return deps;
        }
        // an alias has no value of its own, only its elements have
        Set<Var> unfolded = new LinkedHashSet<Var>();
        CodeGenerator.unfoldVarsToSet( vars, unfolded );
        for ( Var var : unfolded ) {
            addDependencies( var, deps );
        }
        return deps;
    }
    
    private void addDependencies( Var var, BitSet deps ) {
        BitSet varDeps = dependencies.get( var );
        if ( varDeps != null ) {
            deps.or( varDeps );
        } else {
            deps.set( numberOf( var ) );
        }
    }
    
    private boolean dependsOn( Var var, BitSet numbers ) {
        if ( var.getField().isAlias() ) {
            return getDependencies( Collections.singleton( var ) ).intersects( numbers );
        }
        BitSet varDeps = dependencies.get( var );
        return varDeps != null ? varDeps.intersects( numbers ) : numbers.get( numberOf( var ) );
    }
    
    private int numberOf( Var var ) {
        Integer number = varNumbers.get( var );
        if ( number == null ) {
            number = varNumbers.size();
            varNumbers.put( var, number );
        }
        return number;
    }
    
    /**
     * Makes the inputs of a subtask known. They get new values each time the subtask
     * is called, so the values that depend on their values outside become unknown,
     * and the relations that can compute them again become available.
     * 
     * @param inputs inputs of the subtask, with the elements of aliases
     */
    void enterSubtask( Set<Var> inputs ) {
        BitSet inputNumbers = new BitSet();
        for ( Var input : inputs ) {
            inputNumbers.set( numberOf( input ) );
        }
        
        Set<Var> changed = new LinkedHashSet<Var>( inputs );
        for ( Var var : foundVars ) {
            if ( dependsOn( var, inputNumbers ) ) {
                changed.add( var );
            }
        }
        
        for ( Var var : changed ) {
            foundVars.remove( var );
            knownVars.remove( var );
            dependencies.remove( var );
            for ( Rel rel : var.getRels() ) {
                if ( allRels.contains( rel ) ) {
                    addUnknownInputs( rel, Collections.singleton( var ) );
                }
            }
        }
        
        knownVars.addAll( inputs );
        foundVars.addAll( inputs );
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
    
    @Override
    public String toString() {
        return ("Known: " + knownVars + "\n Targets:" + allGoals );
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
        newContext.allRels = allRels;
        newContext.dependencies.putAll( dependencies );
        newContext.varNumbers = varNumbers;
        newContext.hasSubtasks = hasSubtasks;
        return newContext;
    }
    
    private Set<Var> getRelInputsSet(Rel rel) {
        Set<Var> unknownInputs;
        if( (unknownInputs = availableRelsWithUnknownInputs.get( rel )) == null) {
            unknownInputs = new LinkedHashSet<Var>();
            availableRelsWithUnknownInputs.put( rel, unknownInputs );
            allRels.add( rel );
        }
        
        return unknownInputs;
    }
    
}
