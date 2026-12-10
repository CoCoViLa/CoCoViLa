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

import java.awt.*;
import java.awt.event.*;
import java.io.*;

import javax.swing.*;
import javax.swing.text.*;

import ee.ioc.cs.vsle.editor.code.CodeEditor;
import ee.ioc.cs.vsle.editor.code.SpecContext;
import ee.ioc.cs.vsle.util.*;

/**
 * Source code viewer and editor for package component metaclasses.
 */
public class CodeViewer extends JFrame implements ActionListener {

    public enum MODE {
        FILE, SPEC
    }

    // OS X specific properties
    private static final String DOC_FILE = "Window.documentFile";
    private static final String MODIFIED = "Window.documentModified";

    private CodeEditor          editor;
    private JPanel				specText;
    private File				openFile;
    private SpecContext         context;

    private FontChangeEvent.Listener fontListener = new FontChangeEvent.Listener() {
        @Override
        public void fontChanged( FontChangeEvent e ) {
            if( e.getElement() == RuntimeProperties.Fonts.CODE ) {
                getTextArea().setFont( e.getFont() );
            }
        }
    };

    private MODE mode = MODE.FILE;
    private ISpecExtendable extendable;
    /**
     * Returns the main text component for editing the source code.
     * @return the main text component
     */
    JTextComponent getTextArea() {
        return editor.getTextArea();
    }

    /**
     * Opens a file without its package: the other classes of its directory are taken as the
     * package.
     */
    public CodeViewer(File file) {
        this(file, SpecContext.forDirectory(file.getAbsoluteFile().getParentFile()));
    }

    /**
     * @param context the package of the file, for checking its specification and for
     *        completion; variables of a scheme or an object in it are left out, as the file
     *        declares its own
     */
    public CodeViewer(File file, SpecContext context) {
        super();
        this.context = context != null ? context.withoutVariables() : null;
        initLayout();
        openFile( file );
    }

	/**
	 * Edits the extended specification of a scheme or an object: specification statements
	 * that are added to its generated specification.
	 */
	public CodeViewer(ISpecExtendable extendable, SpecContext context) {
	    super(extendable.getTitle());
	    this.extendable = extendable;
	    this.context = context;
	    mode = MODE.SPEC;
	    initLayout();
	    editor.load( extendable.getSpecText() );
	    open();
    }

	public void open() {
        setPreferredSize(new Dimension(550, 450));
        setMinimumSize(getMinimumSize());
        pack();
        setVisible(true);        
    }

	private void initLayout() {
		setDefaultCloseOperation(DISPOSE_ON_CLOSE);
		setLocationByPlatform(true);

		editor = new CodeEditor( mode == MODE.SPEC ? CodeEditor.Content.SPEC_STATEMENTS : CodeEditor.Content.JAVA,
		        context );
		editor.addPropertyChangeListener( CodeEditor.PROPERTY_MODIFIED,
		        evt -> modifiedChanged( Boolean.TRUE.equals( evt.getNewValue() ) ) );
		// Ctrl+click (Cmd+click on macOS) opens a class here, with Shift in a new window
		editor.setClassOpener( ( file, newWindow ) -> {
		    if ( newWindow || mode == MODE.SPEC ) {
		        new CodeViewer( file, context ).open();
		    } else {
		        openFile( file );
		    }
		} );

		FontChangeEvent.addFontChangeListener( fontListener );

		specText = new JPanel(new BorderLayout());
		specText.add(editor.getComponent(), BorderLayout.CENTER);

		getContentPane().add(specText);

		JMenuBar menuBar = new JMenuBar();

		JMenu fileMenu = new JMenu("File");
		fileMenu.setMnemonic(KeyEvent.VK_F);

		JMenuItem new_ = new JMenuItem( "New" );
		new_.setActionCommand( "New" );
		new_.addActionListener(this);
		new_.setEnabled( mode == MODE.FILE );
		fileMenu.add(new_);

		JMenuItem open = new JMenuItem( "Open..." );
		open.setActionCommand( "Open" );
		open.addActionListener(this);
		open.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_O,
		        InputEvent.CTRL_DOWN_MASK));
		open.setEnabled( mode == MODE.FILE );
		fileMenu.add(open);

		fileMenu.add( new JSeparator() );

		JMenuItem save = new JMenuItem( "Save" );
		save.setActionCommand( "Save" );
		save.addActionListener(this);
		save.setMnemonic(KeyEvent.VK_S);
		save.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_S,
		        InputEvent.CTRL_DOWN_MASK));
		fileMenu.add(save);

		JMenuItem saveAs = new JMenuItem( "Save As..." );
		saveAs.setActionCommand( "SaveAs" );
		saveAs.addActionListener(this);
		saveAs.setEnabled( mode == MODE.FILE );
		fileMenu.add(saveAs);

		fileMenu.add( new JSeparator() );

		JMenuItem close = new JMenuItem( "Close" );
		close.setActionCommand( "Close" );
		close.addActionListener(this);
		close.setAccelerator(KeyStroke.getKeyStroke(KeyEvent.VK_W,
		        InputEvent.CTRL_DOWN_MASK));

		fileMenu.add(close);

		menuBar.add(fileMenu);

		JMenu editMenu = new JMenu("Edit");
		editMenu.setMnemonic(KeyEvent.VK_E);

		editMenu.add(editor.getUndoAction());
		editMenu.add(editor.getRedoAction());
		editMenu.add( new JSeparator() );
		JMenuItem find = editMenu.add(editor.getFindAction());
		find.setMnemonic(KeyEvent.VK_F);
		editMenu.add(editor.getReplaceAction());
		editMenu.add(editor.getGoToLineAction());
		editMenu.add( new JSeparator() );
		editMenu.add(editor.getCorrectIndentationAction());

		menuBar.add(editMenu);

		setJMenuBar( menuBar );
	}

	private void openFile( File file ) {
	    if (openFile != null && editor.isModified() && !confirmClose()) {
	        return;
	    }

	    this.openFile = file;
	    getRootPane().putClientProperty(DOC_FILE, file);
	    useFile( file );

		setTitle(file.getAbsolutePath());

		final String fileText = FileFuncs.getFileContents(file);

		SwingUtilities.invokeLater( new Runnable() {
			public void run() {
			    // The new content starts out saved, and the edit history
			    // of the previous content does not apply to it
			    editor.load( fileText );
			    getTextArea().requestFocusInWindow();
			}
		} );
	}

	private boolean saveFile( boolean saveAs ) {

	    if(mode == MODE.SPEC) {
            extendable.setSpecText( getTextArea().getText() );
            editor.markSaved();
            return true;
        }

	    File openFileNew = openFile;

		if( saveAs ) {
			JFileChooser fc = new JFileChooser( ( openFile != null ) ? openFile.getParent() : null );
			fc.setSelectedFile( openFile );
			fc.setFileFilter( new CustomFileFilter( CustomFileFilter.EXT.JAVA ) );

			if ( fc.showSaveDialog( CodeViewer.this ) == JFileChooser.APPROVE_OPTION ) {
			    openFileNew = fc.getSelectedFile();
			} else {
				return false;
			}
		}

		if (FileFuncs.writeFile(openFileNew, getTextArea().getText())) {
		    openFile = openFileNew;
		    useFile( openFile );
		    setTitle(openFile.getAbsolutePath());
		    editor.markSaved();
		    return true;
		}

		JOptionPane.showMessageDialog(this,
		        "Saving to file \"" + openFileNew + "\" failed.\n" +
		        "Make sure the disk is not full and " +
		        "file permissions are correct,\n" +
		        "or try saving with a different file name.",
		        "Error Saving File", JOptionPane.ERROR_MESSAGE);

		return false;
	}

	public void actionPerformed(ActionEvent e) {

		if ( e.getActionCommand().equals( "New" ) ) {
			getTextArea().setText("");
			setTitle( "" );
			JFileChooser fc = new JFileChooser( ( openFile != null ) ? openFile.getParent() : null );
			openFile = null;
			editor.setSourceFile( null );
			fc.setFileFilter( new CustomFileFilter( CustomFileFilter.EXT.JAVA ) );

			if ( fc.showSaveDialog( CodeViewer.this ) == JFileChooser.APPROVE_OPTION ) {
				this.openFile = fc.getSelectedFile();
				setTitle( openFile.getAbsolutePath() );
				useFile( openFile );
			}			
		} else if ( e.getActionCommand().equals( "Open" ) ) {

			JFileChooser fc = new JFileChooser( ( openFile != null ) ? openFile.getParent() : null );
			fc.setFileFilter( new CustomFileFilter( CustomFileFilter.EXT.JAVA ) );
			fc.setDialogType(JFileChooser.OPEN_DIALOG);

			if ( fc.showOpenDialog( null ) == JFileChooser.APPROVE_OPTION ) {

                File file = fc.getSelectedFile();
                openFile( file );
			}

		} else if ( e.getActionCommand().equals( "Save" ) ) {

			saveFile( false );

		} else if ( e.getActionCommand().equals( "SaveAs" ) ) {

			saveFile( true );

		} else if ( e.getActionCommand().equals( "Close" ) ) {
		    if (confirmClose()) {
			dispose();
		    }
		}
	}

	@Override
	public void dispose() {
		if (fontListener != null) {
		    FontChangeEvent.removeFontChangeListener( fontListener );
		    fontListener = null;
		    editor.dispose();
		}
		super.dispose();
	}

    /**
     * Keeps the package while the file is the source of one of its classes, and otherwise
     * takes the classes in the directory of the file as the package.
     */
    /**
     * The window shows {@code file} now: the text is checked against the classes of its
     * package, and its own class is not a link.
     */
    private void useFile( File file ) {
        if ( context == null || !context.isSourceOf( file ) ) {
            context = SpecContext.forDirectory( file.getAbsoluteFile().getParentFile() );
            editor.setContext( context );
        }
        editor.setSourceFile( file );
    }

    /**
     * Puts an asterisk in front of the title while there are unsaved changes.
     */
    private void modifiedChanged(boolean modified) {
        String title;
        if (mode == MODE.FILE && openFile != null) {
            title = openFile.getAbsolutePath();
        } else if(mode == MODE.SPEC) {
            title = extendable.getTitle();
        }
        else return;

        setTitle(modified ? "*" + title : title);
        getRootPane().putClientProperty(MODIFIED, modified);
    }

    /**
     * Confirm close action. If the file is saved, true is returned.
     * Otherwise the user is prompted for a Yes/No/Cancel answer.  True
     * is returned if the user was able to save the file or chose not to save.
     * @return true if it is ok to close, false otherwise
     */
    boolean confirmClose() {
        boolean rv = true; // close silently if there are no changes

        if (editor.isModified()) {
            int answer = JOptionPane.showConfirmDialog(this,
                    "The file " 
                    + (openFile == null ? "" : "'" + openFile.getName() + "' ")
                    + "has been modified. Save changes?",
                    "Save File", JOptionPane.YES_NO_CANCEL_OPTION);

            switch (answer) {
            case JOptionPane.YES_OPTION:
                rv = saveFile(false);
                break;
            case JOptionPane.NO_OPTION:
                rv = true;
                break;
            case JOptionPane.CANCEL_OPTION:
            case JOptionPane.CLOSED_OPTION:
                rv = false;
                break;
            }
        }
        return rv;
    }

    @Override
    protected void processWindowEvent(WindowEvent e) {
        // ask confirmation when window is closed with unsaved content
        if (WindowEvent.WINDOW_CLOSING != e.getID() || confirmClose()) {
            super.processWindowEvent(e);
        }
    }
}
