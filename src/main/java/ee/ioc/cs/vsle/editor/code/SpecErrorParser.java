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

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.swing.SwingUtilities;
import javax.swing.text.BadLocationException;

import org.fife.ui.rsyntaxtextarea.RSyntaxDocument;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.parser.AbstractParser;
import org.fife.ui.rsyntaxtextarea.parser.DefaultParseResult;
import org.fife.ui.rsyntaxtextarea.parser.DefaultParserNotice;
import org.fife.ui.rsyntaxtextarea.parser.ParseResult;
import org.fife.ui.rsyntaxtextarea.parser.ParserNotice;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ee.ioc.cs.vsle.editor.RuntimeProperties;

/**
 * Shows the errors {@link SpecChecker} finds as the user types. RSyntaxTextArea asks for
 * them on the event dispatch thread a moment after the typing stops; loading component
 * specifications may read many files, so the check runs on a background thread, and the
 * text area is asked to fetch the result once it is ready.
 */
final class SpecErrorParser extends AbstractParser {

    private static final Logger logger = LoggerFactory.getLogger( SpecErrorParser.class );

    /** Shared by all editors: checks are short and only the latest text of each matters. */
    private static final ExecutorService CHECKER = Executors.newSingleThreadExecutor( r -> {
        Thread t = new Thread( r, "Specification checker" );
        t.setDaemon( true );
        t.setPriority( Thread.MIN_PRIORITY );
        return t;
    } );

    private final RSyntaxTextArea textArea;
    private final CodeEditor.Content content;
    private final SpecContext context;

    // Confined to the event dispatch thread
    private String checkedText;
    private DefaultParseResult checkedResult;
    private String pendingText;

    /** The text whose check is wanted; the checker skips any other. */
    private volatile String wantedText;
    private volatile boolean disposed;

    SpecErrorParser( RSyntaxTextArea textArea, CodeEditor.Content content, SpecContext context ) {
        this.textArea = textArea;
        this.content = content;
        this.context = context;
    }

    @Override
    public ParseResult parse( RSyntaxDocument doc, String style ) {
        if ( RuntimeProperties.getSpecParserKind() != RuntimeProperties.SpecParserKind.ANTLR ) {
            // the checks follow the ANTLR grammar, which the legacy parser does not
            return new DefaultParseResult( this );
        }
        String text;
        try {
            text = doc.getText( 0, doc.getLength() );
        } catch ( BadLocationException e ) {
            return new DefaultParseResult( this );
        }
        if ( text.equals( checkedText ) ) {
            return checkedResult;
        }
        if ( !text.equals( pendingText ) ) {
            pendingText = text;
            wantedText = text;
            CHECKER.execute( () -> check( text ) );
        }
        return null; // keeps the current errors until the check of the new text is done
    }

    void dispose() {
        disposed = true;
        wantedText = null;
    }

    /** On the checker thread. */
    private void check( String text ) {
        if ( disposed || !text.equals( wantedText ) ) {
            return; // there is newer text to check
        }
        List<SpecChecker.Problem> problems;
        try {
            problems = SpecChecker.check( text, content, context );
        } catch ( RuntimeException | StackOverflowError e ) {
            logger.debug( "Checking the specification failed", e );
            problems = List.of();
        }
        List<SpecChecker.Problem> found = problems;
        SwingUtilities.invokeLater( () -> checked( text, found ) );
    }

    private void checked( String text, List<SpecChecker.Problem> problems ) {
        if ( disposed ) {
            return;
        }
        if ( text.equals( pendingText ) ) {
            pendingText = null;
        }
        DefaultParseResult result = new DefaultParseResult( this );
        for ( SpecChecker.Problem p : problems ) {
            DefaultParserNotice notice = new DefaultParserNotice( this, p.getMessage(), lineOf( text, p.getOffset() ),
                    p.getOffset(), p.getLength() );
            notice.setLevel( ParserNotice.Level.ERROR );
            result.addNotice( notice );
        }
        checkedText = text;
        checkedResult = result;
        if ( textArea.getText().equals( text ) ) {
            textArea.forceReparsing( this );
        }
    }

    private static int lineOf( String text, int offset ) {
        int line = 0;
        for ( int i = 0; i < offset && i < text.length(); i++ ) {
            if ( text.charAt( i ) == '\n' ) {
                line++;
            }
        }
        return line;
    }
}
