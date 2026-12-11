package ee.ioc.cs.vsle.editor;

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


import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.event.ActionEvent;

import javax.swing.JCheckBoxMenuItem;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class EditorActionListenerTest {

    private boolean showGrid;
    private boolean showControls;

    @BeforeEach
    void remember() {
        showGrid = RuntimeProperties.isShowGrid();
        showControls = RuntimeProperties.isShowControls();
    }

    @AfterEach
    void restore() {
        RuntimeProperties.setShowGrid( showGrid );
        RuntimeProperties.setShowControls( showControls );
    }

    @Test
    void viewControlsIsKeptForTheNextStart() {
        click( Menu.CONTROL_PANEL, true );
        assertTrue( RuntimeProperties.isShowControls() );
        click( Menu.CONTROL_PANEL, false );
        assertFalse( RuntimeProperties.isShowControls() );
    }

    @Test
    void viewGridIsKeptForTheNextStart() {
        click( Menu.GRID, true );
        assertTrue( RuntimeProperties.isShowGrid() );
        click( Menu.GRID, false );
        assertFalse( RuntimeProperties.isShowGrid() );
    }

    /** Clicks the View menu's check box, which is then {@code selected}. */
    private static void click( String item, boolean selected ) {
        JCheckBoxMenuItem checkBox = new JCheckBoxMenuItem( item, selected );
        new EditorActionListener().actionPerformed( new ActionEvent( checkBox, ActionEvent.ACTION_PERFORMED, item ) );
    }
}
