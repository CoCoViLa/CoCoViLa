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

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;

import javax.swing.KeyStroke;

import org.fife.ui.rtextarea.RTextArea;

/**
 * The keys of the application's commands. macOS uses Cmd where other systems use Ctrl, as the
 * code editor's text area itself does for copying, undoing and commenting out: {@link #menu}
 * gives a key with the one or the other. Where Cmd with the letter means something else on a
 * Mac, the key is another: Cmd+H hides the application, so Replace is Cmd+Option+F, as in Mac
 * editors, and Highlight Ports Cmd+Shift+H. Redo is Cmd+Shift+Z, as in other Mac applications.
 * The commands of the canvases are on these keys only, not on their letters alone.
 * <p>
 * Completion stays on Ctrl+Space everywhere, as Cmd+Space opens Spotlight, and the text area
 * keeps the Mac's own Ctrl keys for moving the caret (Ctrl+A, Ctrl+E, Ctrl+F and others).
 */
public final class Shortcuts {

    /** The keys of the system this runs on. */
    public static final Shortcuts PLATFORM = new Shortcuts( RTextArea.getDefaultModifier() == InputEvent.META_DOWN_MASK );

    /** Cmd on macOS, Ctrl elsewhere. */
    private final int menuKey;

    public final KeyStroke find;
    public final KeyStroke replace;
    public final KeyStroke goToLine;
    public final KeyStroke correctIndentation;
    public final KeyStroke undo;
    public final KeyStroke redo;
    public final KeyStroke open;
    public final KeyStroke save;
    public final KeyStroke close;
    /** Highlight Ports of an object in a scheme. */
    public final KeyStroke highlightPorts;
    /** The properties of an object in a scheme: Cmd+I as Get Info on a Mac (Cmd+R reloads the scheme). */
    public final KeyStroke properties;

    /** @param mac whether these are the keys of macOS */
    Shortcuts( boolean mac ) {
        menuKey = mac ? InputEvent.META_DOWN_MASK : InputEvent.CTRL_DOWN_MASK;
        find = menu( KeyEvent.VK_F );
        replace = mac ? menu( KeyEvent.VK_F, InputEvent.ALT_DOWN_MASK ) : menu( KeyEvent.VK_H );
        goToLine = menu( KeyEvent.VK_L );
        correctIndentation = menu( KeyEvent.VK_F, InputEvent.SHIFT_DOWN_MASK );
        undo = menu( KeyEvent.VK_Z );
        redo = mac ? menu( KeyEvent.VK_Z, InputEvent.SHIFT_DOWN_MASK ) : menu( KeyEvent.VK_Y );
        open = menu( KeyEvent.VK_O );
        save = menu( KeyEvent.VK_S );
        close = menu( KeyEvent.VK_W );
        highlightPorts = mac ? menu( KeyEvent.VK_H, InputEvent.SHIFT_DOWN_MASK ) : menu( KeyEvent.VK_H );
        properties = menu( KeyEvent.VK_I );
    }

    /** {@code key} with Cmd on macOS and Ctrl elsewhere. */
    public KeyStroke menu( int key ) {
        return menu( key, 0 );
    }

    /** {@code key} with Cmd on macOS and Ctrl elsewhere, and {@code modifiers} as well. */
    public KeyStroke menu( int key, int modifiers ) {
        return KeyStroke.getKeyStroke( key, menuKey | modifiers );
    }

    /** Whether Cmd on macOS, or Ctrl elsewhere, is down in {@code e}. */
    public boolean isMenuKeyDown( InputEvent e ) {
        return ( e.getModifiersEx() & menuKey ) != 0;
    }

    /** Whether {@code e} is a key being pressed as {@code key}, with no other modifier. */
    public static boolean is( KeyEvent e, KeyStroke key ) {
        return e.getID() == KeyEvent.KEY_PRESSED && key.equals( KeyStroke.getKeyStrokeForEvent( e ) );
    }
}
