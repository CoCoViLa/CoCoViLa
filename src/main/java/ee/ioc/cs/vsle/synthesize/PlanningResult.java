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
 * This object represents either one step in an algorithm
 * or a tree with algorithms that solve the corresponding subtasks
 * 
 * @author pavelg
 */
public class PlanningResult {

    private Rel rel;
    private Map<SubtaskRel, EvaluationAlgorithm> solutions;
    
    PlanningResult(Rel rel) {
        this.rel = rel;
    }
    
    PlanningResult(Rel rel, boolean hasSubtasks) {
        this.rel = rel;
        if(hasSubtasks)
            solutions = new LinkedHashMap<SubtaskRel, EvaluationAlgorithm>();
    }
    
    /**
     * @return the rel
     */
    public Rel getRel() {
        return rel;
    }
    
    void addSubtaskAlgorithm( SubtaskRel subtask, EvaluationAlgorithm algorithm ) {
        solutions.put( subtask, algorithm );
    }
    
    EvaluationAlgorithm getSubtaskAlgorithm(SubtaskRel subtask) {
        return solutions.get( subtask );
    }

    /**
     * @return variables whose values this step takes from outside, for the bodies of
     *         its subtasks too
     */
    Set<Var> getVarsRead() {
        Set<Var> read = new HashSet<Var>();
        CodeGenerator.unfoldVarsToSet( rel.getInputs(), read );
        if ( solutions == null ) {
            return read;
        }
        for ( SubtaskRel subtask : solutions.keySet() ) {
            if ( subtask.isIndependent() ) {
                continue;
            }
            Set<Var> readInBody = new HashSet<Var>();
            CodeGenerator.unfoldVarsToSet( subtask.getOutputs(), readInBody );
            EvaluationAlgorithm body = solutions.get( subtask );
            for ( int i = body.size() - 1; i >= 0; i-- ) {
                Set<Var> computed = new HashSet<Var>();
                CodeGenerator.unfoldVarsToSet( body.get( i ).getRel().getOutputs(), computed );
                readInBody.removeAll( computed );
                readInBody.addAll( body.get( i ).getVarsRead() );
            }
            Set<Var> given = new HashSet<Var>();
            CodeGenerator.unfoldVarsToSet( subtask.getInputs(), given );
            readInBody.removeAll( given );
            read.addAll( readInBody );
        }
        return read;
    }

    /**
     * @return variables that the bodies of the dependent subtasks of this step compute
     */
    Set<Var> getVarsComputedInBodies() {
        Set<Var> computed = new HashSet<Var>();
        if ( solutions == null ) {
            return computed;
        }
        for ( SubtaskRel subtask : solutions.keySet() ) {
            if ( subtask.isIndependent() ) {
                continue;
            }
            for ( PlanningResult step : solutions.get( subtask ) ) {
                CodeGenerator.unfoldVarsToSet( step.getRel().getOutputs(), computed );
                computed.addAll( step.getVarsComputedInBodies() );
            }
        }
        return computed;
    }

    @Override
    public String toString() {
        return rel.toString();// + ", solutions=" + solutions + "]";
    }
    
    
}
