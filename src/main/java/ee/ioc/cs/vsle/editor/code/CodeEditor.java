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

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dialog;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;

import org.fife.rsta.ui.GoToDialog;
import org.fife.rsta.ui.search.FindDialog;
import org.fife.rsta.ui.search.ReplaceDialog;
import org.fife.rsta.ui.search.SearchEvent;
import org.fife.rsta.ui.search.SearchListener;
import org.fife.ui.rsyntaxtextarea.AbstractTokenMakerFactory;
import org.fife.ui.rsyntaxtextarea.ErrorStrip;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.TokenMakerFactory;
import org.fife.ui.rsyntaxtextarea.folding.CurlyFoldParser;
import org.fife.ui.rsyntaxtextarea.folding.FoldParserManager;
import org.fife.ui.rsyntaxtextarea.modes.PlainTextTokenMaker;
import org.fife.ui.rtextarea.RTextScrollPane;
import org.fife.ui.rtextarea.SearchContext;
import org.fife.ui.rtextarea.SearchEngine;
import org.fife.ui.rtextarea.SearchResult;

import ee.ioc.cs.vsle.editor.Menu;
import ee.ioc.cs.vsle.editor.RuntimeProperties;
import ee.ioc.cs.vsle.util.FileFuncs;

/**
 * The editor for package class sources and specifications: an {@link RSyntaxTextArea} with
 * specification-aware highlighting, line numbers, folding and find/replace.
 */
public class CodeEditor {

    /** Java source with embedded specifications. */
    public static final String SYNTAX_STYLE_JAVA_WITH_SPEC = "text/x-cocovila-java";
    /** Specification statements without a class around them. */
    public static final String SYNTAX_STYLE_SPEC_STATEMENTS = "text/x-cocovila-spec";
    /** Either of them with syntax highlighting turned off. */
    public static final String SYNTAX_STYLE_PLAIN = "text/x-cocovila-plain";

    /** Fired when the text becomes different from, or equal to, the last saved text. */
    public static final String PROPERTY_MODIFIED = "modified";

    /** What the editor holds. */
    public enum Content {
        /** Java source that may contain specifications: a package class, a scheme's specification. */
        JAVA( SYNTAX_STYLE_JAVA_WITH_SPEC ),
        /** Specification statements alone: the extended specification of a scheme or an object. */
        SPEC_STATEMENTS( SYNTAX_STYLE_SPEC_STATEMENTS );

        final String syntaxStyle;

        Content( String syntaxStyle ) {
            this.syntaxStyle = syntaxStyle;
        }
    }

    static {
        AbstractTokenMakerFactory factory = (AbstractTokenMakerFactory) TokenMakerFactory.getDefaultInstance();
        ClassLoader loader = SpecTokenMaker.class.getClassLoader();
        factory.putMapping( SYNTAX_STYLE_JAVA_WITH_SPEC, SpecTokenMaker.class.getName(), loader );
        factory.putMapping( SYNTAX_STYLE_SPEC_STATEMENTS, SpecTokenMaker.Statements.class.getName(), loader );
        factory.putMapping( SYNTAX_STYLE_PLAIN, PlainTokenMaker.class.getName(), loader );
        FoldParserManager.get().addFoldParserMapping( SYNTAX_STYLE_JAVA_WITH_SPEC, new CurlyFoldParser( true, true ) );
        FoldParserManager.get().addFoldParserMapping( SYNTAX_STYLE_SPEC_STATEMENTS, new CurlyFoldParser( true, false ) );
    }

    /** Plain text in which Ctrl+/ still comments lines out with "//". */
    public static final class PlainTokenMaker extends PlainTextTokenMaker {

        @Override
        public String[] getLineCommentStartAndEnd( int languageIndex ) {
            return new String[] { "//", null };
        }
    }

    /** Behind specification text, so that it stands out from the Java around it. */
    private static final Color SPEC_BACKGROUND = new Color( 0xEEF4FB );

    private final RSyntaxTextArea textArea;
    private final JPanel component;
    private final PropertyChangeSupport changes = new PropertyChangeSupport( this );

    private String savedText = "";
    private boolean modified;

    private final UndoRedoAction undoAction = new UndoRedoAction( true );
    private final UndoRedoAction redoAction = new UndoRedoAction( false );
    private final Action findAction = new EditorAction( "Find...", KeyEvent.VK_F, this::showFindDialog );
    private final Action replaceAction = new EditorAction( "Replace...", KeyEvent.VK_H, this::showReplaceDialog );
    private final Action goToLineAction = new EditorAction( "Go to Line...", KeyEvent.VK_L, this::showGoToLineDialog );
    private Search search;

    /**
     * @param content what the editor holds
     */
    public CodeEditor( Content content ) {
        textArea = new RSyntaxTextArea( 25, 80 );
        boolean highlight = RuntimeProperties.isSyntaxHighlightingOn();
        if ( highlight ) {
            textArea.setSyntaxEditingStyle( content.syntaxStyle );
            textArea.setCodeFoldingEnabled( true );
        } else {
            textArea.setSyntaxEditingStyle( SYNTAX_STYLE_PLAIN );
            textArea.setLineWrap( true );
            textArea.setWrapStyleWord( true );
        }
        textArea.setTabSize( 4 );
        textArea.setMarkOccurrences( true );
        // statements are all specification: a background would tell nothing
        textArea.setSecondaryLanguageBackground( SpecTokenMaker.SPEC_LANGUAGE,
                content == Content.JAVA ? SPEC_BACKGROUND : null );
        Font font = RuntimeProperties.getFont( RuntimeProperties.Fonts.CODE );
        if ( font != null ) { // null until the settings are loaded
            textArea.setFont( font );
        }

        RTextScrollPane scrollPane = new RTextScrollPane( textArea, true );
        scrollPane.setFoldIndicatorEnabled( highlight );

        component = new JPanel( new BorderLayout() );
        component.add( scrollPane, BorderLayout.CENTER );
        component.add( new ErrorStrip( textArea ), BorderLayout.EAST );

        textArea.getDocument().addDocumentListener( new DocumentListener() {
            @Override
            public void insertUpdate( DocumentEvent e ) {
                textChanged();
            }

            @Override
            public void removeUpdate( DocumentEvent e ) {
                textChanged();
            }

            @Override
            public void changedUpdate( DocumentEvent e ) {
                // attribute changes only
            }
        } );

        for ( Action action : new Action[] { findAction, replaceAction, goToLineAction } ) {
            KeyStroke key = (KeyStroke) action.getValue( Action.ACCELERATOR_KEY );
            textArea.getInputMap().put( key, action.getValue( Action.NAME ) );
            textArea.getActionMap().put( action.getValue( Action.NAME ), action );
        }
    }

    /** The text area, for reading and changing the text. */
    public RSyntaxTextArea getTextArea() {
        return textArea;
    }

    /** The component to add to a window: the text area with its gutter and error strip. */
    public JComponent getComponent() {
        return component;
    }

    /** Replaces the text, forgets the edit history and takes the new text as saved. */
    public void load( String text ) {
        textArea.setText( text );
        textArea.setCaretPosition( 0 );
        textArea.discardAllEdits();
        markSaved();
        undoAction.update();
        redoAction.update();
    }

    /** Takes the current text as saved: {@link #isModified()} is false until it changes again. */
    public void markSaved() {
        savedText = textArea.getText();
        updateModified();
    }

    /** Whether the text differs from the last saved text. */
    public boolean isModified() {
        return modified;
    }

    public void addPropertyChangeListener( String property, PropertyChangeListener listener ) {
        changes.addPropertyChangeListener( property, listener );
    }

    public Action getUndoAction() {
        return undoAction;
    }

    public Action getRedoAction() {
        return redoAction;
    }

    public Action getFindAction() {
        return findAction;
    }

    public Action getReplaceAction() {
        return replaceAction;
    }

    public Action getGoToLineAction() {
        return goToLineAction;
    }

    /** Undo and redo buttons for a toolbar. */
    public JComponent createUndoRedoButtons() {
        JPanel panel = new JPanel( new FlowLayout( FlowLayout.LEFT, 2, 0 ) );
        panel.setOpaque( false );
        for ( Action action : new Action[] { undoAction, redoAction } ) {
            JButton button = new JButton( action );
            button.setHideActionText( true );
            panel.add( button );
        }
        return panel;
    }

    public void showFindDialog() {
        search().showFind();
    }

    public void showReplaceDialog() {
        search().showReplace();
    }

    public void showGoToLineDialog() {
        Window owner = SwingUtilities.getWindowAncestor( textArea );
        GoToDialog dialog = owner instanceof Dialog ? new GoToDialog( (Dialog) owner )
                : new GoToDialog( (Frame) ( owner instanceof Frame ? owner : null ) );
        dialog.setMaxLineNumberAllowed( textArea.getLineCount() );
        dialog.setLocationRelativeTo( textArea );
        dialog.setVisible( true );
        int line = dialog.getLineNumber();
        if ( line > 0 ) {
            try {
                textArea.setCaretPosition( textArea.getLineStartOffset( line - 1 ) );
            } catch ( BadLocationException e ) {
                // the dialog does not allow lines past the end
            }
        }
        dialog.dispose();
    }

    /** Closes the dialogs of the editor. */
    public void dispose() {
        if ( search != null ) {
            search.dispose();
        }
    }

    private void textChanged() {
        updateModified();
        // the undo manager hears of the edit after the document listeners
        SwingUtilities.invokeLater( () -> {
            undoAction.update();
            redoAction.update();
        } );
    }

    private void updateModified() {
        boolean nowModified = !textArea.getText().equals( savedText );
        if ( nowModified != modified ) {
            modified = nowModified;
            changes.firePropertyChange( PROPERTY_MODIFIED, !nowModified, nowModified );
        }
    }

    private Search search() {
        if ( search == null ) {
            search = new Search();
        }
        return search;
    }

    private final class UndoRedoAction extends AbstractAction {

        private final boolean undo;

        UndoRedoAction( boolean undo ) {
            super( undo ? Menu.UNDO : Menu.REDO );
            this.undo = undo;
            // a large icon only: toolbar buttons show it, menu items do not
            putValue( LARGE_ICON_KEY, FileFuncs.getImageIcon( undo ? "images/undo.png" : "images/redo.png", false ) );
            putValue( SHORT_DESCRIPTION, getValue( NAME ) );
            putValue( ACCELERATOR_KEY, KeyStroke.getKeyStroke( undo ? KeyEvent.VK_Z : KeyEvent.VK_Y,
                    InputEvent.CTRL_DOWN_MASK ) );
            setEnabled( false );
        }

        @Override
        public void actionPerformed( ActionEvent e ) {
            if ( undo && textArea.canUndo() ) {
                textArea.undoLastAction();
            } else if ( !undo && textArea.canRedo() ) {
                textArea.redoLastAction();
            }
            undoAction.update();
            redoAction.update();
            textArea.requestFocusInWindow();
        }

        void update() {
            setEnabled( undo ? textArea.canUndo() : textArea.canRedo() );
        }
    }

    private static final class EditorAction extends AbstractAction {

        private final Runnable run;

        EditorAction( String name, int key, Runnable run ) {
            super( name );
            this.run = run;
            putValue( ACCELERATOR_KEY, KeyStroke.getKeyStroke( key, InputEvent.CTRL_DOWN_MASK ) );
        }

        @Override
        public void actionPerformed( ActionEvent e ) {
            run.run();
        }
    }

    /** The find and replace dialogs, which share what to search for. */
    private final class Search implements SearchListener {

        private final FindDialog findDialog;
        private final ReplaceDialog replaceDialog;

        Search() {
            Window owner = SwingUtilities.getWindowAncestor( textArea );
            if ( owner instanceof Dialog ) {
                findDialog = new FindDialog( (Dialog) owner, this );
                replaceDialog = new ReplaceDialog( (Dialog) owner, this );
            } else {
                Frame frame = owner instanceof Frame ? (Frame) owner : null;
                findDialog = new FindDialog( frame, this );
                replaceDialog = new ReplaceDialog( frame, this );
            }
            replaceDialog.setSearchContext( findDialog.getSearchContext() );
        }

        void showFind() {
            replaceDialog.setVisible( false );
            findDialog.setVisible( true );
        }

        void showReplace() {
            findDialog.setVisible( false );
            replaceDialog.setVisible( true );
        }

        void dispose() {
            findDialog.dispose();
            replaceDialog.dispose();
        }

        @Override
        public void searchEvent( SearchEvent e ) {
            SearchContext context = e.getSearchContext();
            SearchResult result;
            switch ( e.getType() ) {
            case MARK_ALL:
                SearchEngine.markAll( textArea, context );
                return;
            case FIND:
                result = SearchEngine.find( textArea, context );
                break;
            case REPLACE:
                result = SearchEngine.replace( textArea, context );
                break;
            case REPLACE_ALL:
                result = SearchEngine.replaceAll( textArea, context );
                JOptionPane.showMessageDialog( replaceDialog, result.getCount() + " occurrences replaced." );
                return;
            default:
                return;
            }
            if ( !result.wasFound() || result.isWrapped() ) {
                UIManager.getLookAndFeel().provideErrorFeedback( textArea );
            }
        }

        @Override
        public String getSelectedText() {
            return textArea.getSelectedText();
        }
    }
}
