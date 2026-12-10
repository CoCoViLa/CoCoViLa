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

import java.awt.event.*;

public class KeyOps implements KeyListener {

	/**
	 * The number of pixels a key press moves the selected objects.
	 */
	public static int MOVE_STEP = 5;
	
	private Canvas canvas;

	public KeyOps(Canvas canvas) {
		this.canvas = canvas;
	}

	/**
	 * Highlight Ports and Properties, on their keys with Cmd (Ctrl). Clone is the
	 * editor's action, bound to its key in the window.
	 */
	public void keyPressed(KeyEvent e) {
		if (Shortcuts.is(e, Shortcuts.PLATFORM.highlightPorts)) {
			canvas.hilightPorts();
			e.consume();
		} else if (Shortcuts.is(e, Shortcuts.PLATFORM.properties)) {
			canvas.openPropertiesDialog();
			e.consume();
		}
	} // keyPressed

	public void keyTyped(KeyEvent e) {
		// ignore
	} // keyTyped

	public void keyReleased(KeyEvent e) {

		if (e.getKeyCode() == 39) { // event: move shape to right, key: right arrow key
			canvas.moveObjects(MOVE_STEP, 0);
		} else if (e.getKeyCode() == 37) { // event: move shape to left, key: left arrow key
			canvas.moveObjects(-MOVE_STEP, 0);
		} else if (e.getKeyCode() == 38) { // event: move shape up, key: up arrow key
			canvas.moveObjects(0, -MOVE_STEP);
		} else if (e.getKeyCode() == 40) { // event: move shape down, key: down arrow key
			canvas.moveObjects(0, MOVE_STEP);
		} else if (e.getKeyCode() == 27) {	// event: escape key, return to selection
			// setState() takes care of cancelAdding() if needed
			canvas.mListener.setState(State.selection);
		}
	} // keyReleased
	
	void destroy() {
	    canvas = null;
	}
}
