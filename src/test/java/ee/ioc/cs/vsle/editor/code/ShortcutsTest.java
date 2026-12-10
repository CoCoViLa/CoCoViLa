package ee.ioc.cs.vsle.editor.code;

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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.awt.event.KeyEvent;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.swing.KeyStroke;

import org.junit.jupiter.api.Test;

/** The keys of the editor's commands on macOS and on other systems. */
public class ShortcutsTest {

    private static List<KeyStroke> all( Shortcuts keys ) {
        return List.of( keys.find, keys.replace, keys.goToLine, keys.correctIndentation, keys.undo, keys.redo,
                keys.open, keys.save, keys.close );
    }

    @Test
    public void macUsesCmdAndItsOwnKeysForReplaceAndRedo() {
        Shortcuts mac = new Shortcuts( true );
        assertEquals( KeyStroke.getKeyStroke( "meta F" ), mac.find );
        assertEquals( KeyStroke.getKeyStroke( "meta alt F" ), mac.replace, "Cmd+H hides the application" );
        assertEquals( KeyStroke.getKeyStroke( "meta L" ), mac.goToLine );
        assertEquals( KeyStroke.getKeyStroke( "meta shift F" ), mac.correctIndentation );
        assertEquals( KeyStroke.getKeyStroke( "meta Z" ), mac.undo );
        assertEquals( KeyStroke.getKeyStroke( "meta shift Z" ), mac.redo );
        assertEquals( KeyStroke.getKeyStroke( "meta O" ), mac.open );
        assertEquals( KeyStroke.getKeyStroke( "meta S" ), mac.save );
        assertEquals( KeyStroke.getKeyStroke( "meta W" ), mac.close );
        for ( KeyStroke key : all( mac ) ) {
            assertFalse( key.toString().contains( "ctrl" ), key + ": Ctrl is for moving the caret on a Mac" );
        }
    }

    @Test
    public void otherSystemsUseCtrl() {
        Shortcuts other = new Shortcuts( false );
        assertEquals( KeyStroke.getKeyStroke( "ctrl F" ), other.find );
        assertEquals( KeyStroke.getKeyStroke( "ctrl H" ), other.replace );
        assertEquals( KeyStroke.getKeyStroke( "ctrl L" ), other.goToLine );
        assertEquals( KeyStroke.getKeyStroke( "ctrl shift F" ), other.correctIndentation );
        assertEquals( KeyStroke.getKeyStroke( "ctrl Z" ), other.undo );
        assertEquals( KeyStroke.getKeyStroke( "ctrl Y" ), other.redo );
        assertEquals( KeyStroke.getKeyStroke( "ctrl O" ), other.open );
        assertEquals( KeyStroke.getKeyStroke( "ctrl S" ), other.save );
        assertEquals( KeyStroke.getKeyStroke( "ctrl W" ), other.close );
    }

    @Test
    public void noTwoCommandsShareAKey() {
        for ( boolean mac : new boolean[] { true, false } ) {
            Set<KeyStroke> keys = new HashSet<>( all( new Shortcuts( mac ) ) );
            assertEquals( 9, keys.size(), mac ? "mac" : "other" );
        }
    }

    /** Completion is AutoComplete's: Ctrl+Space on every system. */
    @Test
    public void completionStaysOnCtrlSpace() {
        assertEquals( KeyStroke.getKeyStroke( KeyEvent.VK_SPACE, java.awt.event.InputEvent.CTRL_DOWN_MASK ),
                org.fife.ui.autocomplete.AutoCompletion.getDefaultTriggerKey() );
    }
}
