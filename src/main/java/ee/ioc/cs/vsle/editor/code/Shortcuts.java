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

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;

import javax.swing.KeyStroke;

import org.fife.ui.rtextarea.RTextArea;

/**
 * The keys of the code editor's commands and of the windows it is in. macOS uses Cmd where other
 * systems use Ctrl, as the text area itself does for copying, undoing and commenting out. Where
 * Cmd with the letter means something else on a Mac, the key is the one Mac editors use: Cmd+H
 * hides the application, so Replace is Cmd+Option+F, and Redo is Cmd+Shift+Z.
 * <p>
 * Completion stays on Ctrl+Space everywhere, as Cmd+Space opens Spotlight, and the text area
 * keeps the Mac's own Ctrl keys for moving the caret (Ctrl+A, Ctrl+E, Ctrl+F and others).
 */
public final class Shortcuts {

    /** The keys of the system this runs on. */
    public static final Shortcuts PLATFORM = new Shortcuts( RTextArea.getDefaultModifier() == InputEvent.META_DOWN_MASK );

    public final KeyStroke find;
    public final KeyStroke replace;
    public final KeyStroke goToLine;
    public final KeyStroke correctIndentation;
    public final KeyStroke undo;
    public final KeyStroke redo;
    public final KeyStroke open;
    public final KeyStroke save;
    public final KeyStroke close;

    /** @param mac whether these are the keys of macOS */
    Shortcuts( boolean mac ) {
        int menu = mac ? InputEvent.META_DOWN_MASK : InputEvent.CTRL_DOWN_MASK;
        find = KeyStroke.getKeyStroke( KeyEvent.VK_F, menu );
        replace = mac ? KeyStroke.getKeyStroke( KeyEvent.VK_F, menu | InputEvent.ALT_DOWN_MASK )
                : KeyStroke.getKeyStroke( KeyEvent.VK_H, menu );
        goToLine = KeyStroke.getKeyStroke( KeyEvent.VK_L, menu );
        correctIndentation = KeyStroke.getKeyStroke( KeyEvent.VK_F, menu | InputEvent.SHIFT_DOWN_MASK );
        undo = KeyStroke.getKeyStroke( KeyEvent.VK_Z, menu );
        redo = mac ? KeyStroke.getKeyStroke( KeyEvent.VK_Z, menu | InputEvent.SHIFT_DOWN_MASK )
                : KeyStroke.getKeyStroke( KeyEvent.VK_Y, menu );
        open = KeyStroke.getKeyStroke( KeyEvent.VK_O, menu );
        save = KeyStroke.getKeyStroke( KeyEvent.VK_S, menu );
        close = KeyStroke.getKeyStroke( KeyEvent.VK_W, menu );
    }
}
