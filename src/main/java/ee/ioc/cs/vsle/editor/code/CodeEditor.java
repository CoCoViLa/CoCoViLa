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

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Frame;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;
import java.io.File;
import java.util.List;
import java.util.function.BiConsumer;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;
import javax.swing.text.Element;

import org.fife.rsta.ui.GoToDialog;
import org.fife.rsta.ui.search.FindDialog;
import org.fife.rsta.ui.search.ReplaceDialog;
import org.fife.rsta.ui.search.SearchEvent;
import org.fife.rsta.ui.search.SearchListener;
import org.fife.ui.autocomplete.AutoCompletion;
import org.fife.ui.rsyntaxtextarea.AbstractTokenMakerFactory;
import org.fife.ui.rsyntaxtextarea.ErrorStrip;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.TokenMakerFactory;
import org.fife.ui.rsyntaxtextarea.folding.CurlyFoldParser;
import org.fife.ui.rsyntaxtextarea.folding.FoldParserManager;
import org.fife.ui.rsyntaxtextarea.modes.PlainTextTokenMaker;
import org.fife.ui.rsyntaxtextarea.parser.ParserNotice;
import org.fife.ui.rtextarea.Gutter;
import org.fife.ui.rtextarea.RTextAreaUI;
import org.fife.ui.rtextarea.RTextScrollPane;
import org.fife.ui.rtextarea.SearchContext;
import org.fife.ui.rtextarea.SearchEngine;
import org.fife.ui.rtextarea.SearchResult;

import ee.ioc.cs.vsle.editor.Menu;
import ee.ioc.cs.vsle.editor.RuntimeProperties;
import ee.ioc.cs.vsle.editor.Shortcuts;
import ee.ioc.cs.vsle.util.FileFuncs;

/**
 * The editor for package class sources and specifications: an {@link RSyntaxTextArea} with
 * specification-aware highlighting, line numbers, folding, find/replace, completion in Java
 * code and, when it knows the package ({@link SpecContext}), error checking while typing,
 * completion of types and variables in specifications, and Ctrl+click (Cmd+click on macOS)
 * on a class name to open its source.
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

    /** Plain text in which Ctrl+/ (Cmd+/ on macOS) still comments lines out with "//". */
    public static final class PlainTokenMaker extends PlainTextTokenMaker {

        @Override
        public String[] getLineCommentStartAndEnd( int languageIndex ) {
            return new String[] { "//", null };
        }
    }

    /** Behind specification text, so that it stands out from the Java around it. */
    private static final Color SPEC_BACKGROUND = new Color( 0xEEF4FB );
    private static final Icon ERROR_ICON = new ErrorIcon();

    private final Content content;
    private final RSyntaxTextArea textArea;
    private final RTextScrollPane scrollPane;
    private final JPanel component;
    private final PropertyChangeSupport changes = new PropertyChangeSupport( this );

    private String savedText = "";
    private boolean modified;

    private final UndoRedoAction undoAction = new UndoRedoAction( true );
    private final UndoRedoAction redoAction = new UndoRedoAction( false );
    private final Action findAction = new EditorAction( "Find...", Shortcuts.PLATFORM.find, this::showFindDialog );
    private final Action replaceAction = new EditorAction( "Replace...", Shortcuts.PLATFORM.replace, this::showReplaceDialog );
    private final Action goToLineAction = new EditorAction( "Go to Line...", Shortcuts.PLATFORM.goToLine,
            this::showGoToLineDialog );
    private final Action correctIndentationAction = new EditorAction( "Correct Indentation",
            Shortcuts.PLATFORM.correctIndentation, this::correctIndentation );
    private Search search;

    private SpecContext context;
    private SpecErrorParser checker;
    private CodeCompletionProvider completions;
    private AutoCompletion completion;
    private SpecLinkGenerator links;
    private File sourceFile;

    /**
     * @param content what the editor holds
     * @param context the package the text belongs to, or null: without it, there is no error
     *        checking, completion in specifications or opening of classes
     */
    public CodeEditor( Content content, SpecContext context ) {
        this.content = content;
        textArea = new RSyntaxTextArea( 25, 80 ) {
            @Override
            protected RTextAreaUI createRTextAreaUI() {
                return new SpecTextAreaUI( this );
            }
        };
        boolean highlight = RuntimeProperties.isSyntaxHighlightingOn();
        if ( highlight ) {
            textArea.setSyntaxEditingStyle( content.syntaxStyle );
            textArea.setCodeFoldingEnabled( true );
        } else {
            textArea.setSyntaxEditingStyle( SYNTAX_STYLE_PLAIN );
            textArea.setLineWrap( true );
            textArea.setWrapStyleWord( true );
        }
        textArea.setTabSize( Indentation.DEFAULT_TAB_SIZE );
        textArea.setMarkOccurrences( true );
        // statements are all specification: a background would tell nothing
        textArea.setSecondaryLanguageBackground( SpecTokenMaker.SPEC_LANGUAGE,
                content == Content.JAVA ? SPEC_BACKGROUND : null );
        Font font = RuntimeProperties.getFont( RuntimeProperties.Fonts.CODE );
        if ( font != null ) { // null until the settings are loaded
            textArea.setFont( font );
        }

        scrollPane = new RTextScrollPane( textArea, true );
        scrollPane.setFoldIndicatorEnabled( highlight );
        scrollPane.setIconRowHeaderEnabled( true );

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
        textArea.addPropertyChangeListener( RSyntaxTextArea.PARSER_NOTICES_PROPERTY, e -> showNoticesInGutter() );

        for ( Action action : new Action[] { findAction, replaceAction, goToLineAction, correctIndentationAction } ) {
            KeyStroke key = (KeyStroke) action.getValue( Action.ACCELERATOR_KEY );
            textArea.getInputMap().put( key, action.getValue( Action.NAME ) );
            textArea.getActionMap().put( action.getValue( Action.NAME ), action );
        }
        JPopupMenu popup = textArea.getPopupMenu();
        if ( popup != null ) {
            popup.addSeparator();
            popup.add( new JMenuItem( correctIndentationAction ) );
        }

        setContext( context );
    }

    /**
     * Changes the package the text belongs to, as when the text is saved in another directory.
     * The text is checked again against the new package.
     *
     * @param newContext the package, or null to stop checking, completion in specifications and
     *        opening of classes; Java code is still completed, with the classes of no package
     */
    public void setContext( SpecContext newContext ) {
        useContext( newContext, true );
    }

    /** @param completing whether the text is completed, as it is until the editor is disposed */
    private void useContext( SpecContext newContext, boolean completing ) {
        if ( checker != null ) {
            textArea.removeParser( checker );
            checker.dispose();
            checker = null;
        }
        if ( completion != null ) {
            completion.uninstall();
            completions.dispose();
            completion = null;
            completions = null;
        }
        context = newContext;
        if ( links != null ) {
            links.setContext( newContext );
        }
        if ( newContext != null ) {
            checker = new SpecErrorParser( textArea, content, newContext );
            textArea.addParser( checker );
            // the text area parses again only after an edit
            textArea.forceReparsing( checker );
        }
        if ( completing && CodeCompletionProvider.hasCompletions( content, newContext ) ) {
            completions = new CodeCompletionProvider( textArea, content, newContext );
            completion = completions.install( textArea );
        }
    }

    /** The package the text belongs to, or null. */
    public SpecContext getContext() {
        return context;
    }

    /** The text area, for reading and changing the text. */
    public RSyntaxTextArea getTextArea() {
        return textArea;
    }

    /** The component to add to a window: the text area with its gutter and error strip. */
    public JComponent getComponent() {
        return component;
    }

    /**
     * Opens class names with Ctrl+click, Cmd+click on macOS: underlines a class of the package
     * under the mouse while the key is held and gives its source file to {@code opener}, along
     * with whether Shift was held too. Does nothing while the editor has no package.
     */
    public void setClassOpener( BiConsumer<File, Boolean> opener ) {
        links = SpecLinkGenerator.install( textArea, context, opener );
        links.setOwnSource( sourceFile );
    }

    /**
     * Sets the file the text is from, or null. Its own class is not a link: opening it would
     * only load the same file again.
     */
    public void setSourceFile( File file ) {
        sourceFile = file;
        if ( links != null ) {
            links.setOwnSource( file );
        }
    }

    /** Replaces the text, forgets the edit history and takes the new text as saved. Null is no text. */
    public void load( String text ) {
        useIndentationOf( text );
        textArea.setText( text );
        textArea.setCaretPosition( 0 );
        textArea.discardAllEdits();
        markSaved();
        undoAction.update();
        redoAction.update();
    }

    /** Replaces the text as an edit that can be undone, as when it is generated again. */
    public void setText( String text ) {
        useIndentationOf( text );
        textArea.setText( text );
    }

    /**
     * Indents as {@code text} is indented: Tab, and the indentation after an opening brace, give
     * spaces in a text indented with spaces, as many as it takes for a level, and a tab otherwise.
     */
    private Indentation useIndentationOf( String text ) {
        Indentation indentation = Indentation.of( text == null ? "" : text ); // no extended specification yet
        textArea.setTabsEmulated( indentation.usesSpaces() );
        textArea.setTabSize( indentation.getTabSize() );
        return indentation;
    }

    /**
     * Indents the lines of the selection, or all lines if nothing is selected, by how deeply
     * their code is nested (see {@link Indentation#correct}), as one edit. The lines stay
     * selected.
     */
    public void correctIndentation() {
        String text = textArea.getText();
        Indentation indentation = useIndentationOf( text );
        Element root = textArea.getDocument().getDefaultRootElement();
        int selectionStart = textArea.getSelectionStart();
        int selectionEnd = textArea.getSelectionEnd();
        boolean selection = selectionStart != selectionEnd;
        int first = 0;
        int last = root.getElementCount() - 1;
        if ( selection ) {
            first = root.getElementIndex( selectionStart );
            last = root.getElementIndex( selectionEnd );
            if ( last > first && root.getElement( last ).getStartOffset() == selectionEnd ) {
                last--; // the selection ends where a line starts: that line is not in it
            }
        }
        List<Indentation.Change> changes = indentation.correct( text, first, last, content );
        if ( changes.isEmpty() ) {
            return;
        }
        textArea.beginAtomicEdit();
        try {
            for ( int i = changes.size() - 1; i >= 0; i-- ) {
                Indentation.Change change = changes.get( i );
                int start = root.getElement( change.line ).getStartOffset();
                textArea.getDocument().remove( start, change.oldLength );
                textArea.getDocument().insertString( start, change.whitespace, null );
            }
        } catch ( BadLocationException e ) {
            throw new IllegalStateException( e ); // the changes are made from this text
        } finally {
            textArea.endAtomicEdit();
        }
        if ( selection ) {
            textArea.select( root.getElement( first ).getStartOffset(), root.getElement( last ).getEndOffset() - 1 );
        }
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

    public Action getCorrectIndentationAction() {
        return correctIndentationAction;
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

    /** Stops the background work of the editor and closes its dialogs. */
    public void dispose() {
        useContext( null, false );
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

    private void showNoticesInGutter() {
        Gutter gutter = scrollPane.getGutter();
        gutter.removeAllTrackingIcons();
        for ( ParserNotice notice : textArea.getParserNotices() ) {
            try {
                gutter.addLineTrackingIcon( notice.getLine(), ERROR_ICON, notice.getMessage() );
            } catch ( BadLocationException e ) {
                // the notice is for text that has been deleted since
            }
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
            putValue( ACCELERATOR_KEY, undo ? Shortcuts.PLATFORM.undo : Shortcuts.PLATFORM.redo );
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

        EditorAction( String name, KeyStroke key, Runnable run ) {
            super( name );
            this.run = run;
            putValue( ACCELERATOR_KEY, key );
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

    /** A small red circle with a white cross, for lines with errors. */
    private static final class ErrorIcon implements Icon {

        private static final int SIZE = 12;

        @Override
        public void paintIcon( Component c, Graphics g, int x, int y ) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint( RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON );
            g2.setColor( new Color( 0xD32F2F ) );
            g2.fillOval( x, y, SIZE, SIZE );
            g2.setColor( Color.WHITE );
            g2.setStroke( new BasicStroke( 1.6f ) );
            g2.drawLine( x + 4, y + 4, x + SIZE - 4, y + SIZE - 4 );
            g2.drawLine( x + SIZE - 4, y + 4, x + 4, y + SIZE - 4 );
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return SIZE;
        }

        @Override
        public int getIconHeight() {
            return SIZE;
        }
    }
}
