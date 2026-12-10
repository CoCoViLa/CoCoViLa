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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.swing.JPanel;
import javax.swing.KeyStroke;

import org.junit.jupiter.api.Test;

/** The keys of the application's commands on macOS and on other systems. */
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
        assertEquals( KeyStroke.getKeyStroke( "meta shift H" ), mac.highlightPorts, "Cmd+H hides the application" );
        assertEquals( KeyStroke.getKeyStroke( "meta I" ), mac.properties );
        assertEquals( KeyStroke.getKeyStroke( "meta N" ), mac.menu( KeyEvent.VK_N ) );
        assertEquals( KeyStroke.getKeyStroke( "meta shift S" ), mac.menu( KeyEvent.VK_S, InputEvent.SHIFT_DOWN_MASK ) );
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
        assertEquals( KeyStroke.getKeyStroke( "ctrl H" ), other.highlightPorts );
        assertEquals( KeyStroke.getKeyStroke( "ctrl I" ), other.properties, "Ctrl+R reloads the scheme" );
        assertEquals( KeyStroke.getKeyStroke( "ctrl N" ), other.menu( KeyEvent.VK_N ) );
        assertEquals( KeyStroke.getKeyStroke( "ctrl shift S" ), other.menu( KeyEvent.VK_S, InputEvent.SHIFT_DOWN_MASK ) );
    }

    /** The Class Editor's canvas reads its keys itself, to move a shape to the front or the back. */
    @Test
    public void theMenuKeyIsCmdOnAMacAndCtrlElsewhere() {
        JPanel source = new JPanel();
        KeyEvent cmdMinus = new KeyEvent( source, KeyEvent.KEY_RELEASED, 0, InputEvent.META_DOWN_MASK, KeyEvent.VK_MINUS,
                KeyEvent.CHAR_UNDEFINED );
        KeyEvent ctrlMinus = new KeyEvent( source, KeyEvent.KEY_RELEASED, 0, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_MINUS,
                KeyEvent.CHAR_UNDEFINED );
        KeyEvent minus = new KeyEvent( source, KeyEvent.KEY_RELEASED, 0, 0, KeyEvent.VK_MINUS, KeyEvent.CHAR_UNDEFINED );
        Shortcuts mac = new Shortcuts( true );
        Shortcuts other = new Shortcuts( false );
        assertTrue( mac.isMenuKeyDown( cmdMinus ) );
        assertFalse( mac.isMenuKeyDown( ctrlMinus ), "Ctrl+click is a right click on a Mac" );
        assertFalse( mac.isMenuKeyDown( minus ) );
        assertTrue( other.isMenuKeyDown( ctrlMinus ) );
        assertFalse( other.isMenuKeyDown( cmdMinus ) );
        assertFalse( other.isMenuKeyDown( minus ) );
    }

    /** A canvas command runs once, as its key is pressed, and not on its letter alone. */
    @Test
    public void aKeyIsPressedWithExactlyItsModifiers() {
        JPanel source = new JPanel();
        KeyStroke clone = KeyStroke.getKeyStroke( "ctrl D" );
        assertTrue( Shortcuts.is( new KeyEvent( source, KeyEvent.KEY_PRESSED, 0, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_D,
                KeyEvent.CHAR_UNDEFINED ), clone ) );
        assertFalse( Shortcuts.is( new KeyEvent( source, KeyEvent.KEY_PRESSED, 0, 0, KeyEvent.VK_D, 'd' ), clone ),
                "the letter alone" );
        assertFalse( Shortcuts.is( new KeyEvent( source, KeyEvent.KEY_RELEASED, 0, InputEvent.CTRL_DOWN_MASK, KeyEvent.VK_D,
                KeyEvent.CHAR_UNDEFINED ), clone ), "released: the key ran as it was pressed" );
        assertFalse( Shortcuts.is( new KeyEvent( source, KeyEvent.KEY_PRESSED, 0,
                InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK, KeyEvent.VK_D, KeyEvent.CHAR_UNDEFINED ), clone ) );
        assertTrue( Shortcuts.is( new KeyEvent( source, KeyEvent.KEY_PRESSED, 0,
                InputEvent.META_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK, KeyEvent.VK_H, KeyEvent.CHAR_UNDEFINED ),
                new Shortcuts( true ).highlightPorts ) );
    }

    /** Of the code editor's commands; Highlight Ports is in another window. */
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
        assertEquals( KeyStroke.getKeyStroke( KeyEvent.VK_SPACE, InputEvent.CTRL_DOWN_MASK ),
                org.fife.ui.autocomplete.AutoCompletion.getDefaultTriggerKey() );
    }
}
