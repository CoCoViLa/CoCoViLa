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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;

import org.antlr.v4.runtime.ANTLRInputStream;
import org.antlr.v4.runtime.BaseErrorListener;
import org.antlr.v4.runtime.CharStream;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.LexerNoViableAltException;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.RecognitionException;
import org.antlr.v4.runtime.Recognizer;
import org.antlr.v4.runtime.Token;
import org.antlr.v4.runtime.tree.ParseTreeListener;
import org.antlr.v4.runtime.tree.ParseTreeWalker;
import org.antlr.v4.runtime.tree.RuleNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ee.ioc.cs.vsle.parser.SpecificationLanguageListenerImpl;
import ee.ioc.cs.vsle.parser.generated.SpecificationLanguageLexer;
import ee.ioc.cs.vsle.parser.generated.SpecificationLanguageParser;
import ee.ioc.cs.vsle.synthesize.SpecParseException;
import ee.ioc.cs.vsle.synthesize.UnknownVariableException;

/**
 * Finds the errors in the specification of a text without synthesizing it, with the ANTLR
 * specification parser: syntax errors at the offending token, then, if the syntax is right,
 * the errors the parser finds while loading the specification and the component
 * specifications it uses, at the statement being loaded.
 */
public final class SpecChecker {

    private static final Logger logger = LoggerFactory.getLogger( SpecChecker.class );

    /**
     * Statements are checked inside a specification of this name. The leading space matters:
     * the lexer skips the text up to the specification marker only when that is the longest
     * match, and at offset 0 a comment from the marker to the closing "*}{@code /}" is longer.
     */
    static final String STATEMENTS_PREFIX = " /*@ specification CocovilaExtendedSpecification {";
    private static final String STATEMENTS_SUFFIX = "\n}@*/";
    private static final int MAX_SYNTAX_ERRORS = 20;

    /** An error at a range of the text. */
    public static final class Problem {

        private final int offset;
        private final int length;
        private final String message;

        Problem( int offset, int length, String message ) {
            this.offset = offset;
            this.length = length;
            this.message = message;
        }

        public int getOffset() {
            return offset;
        }

        public int getLength() {
            return length;
        }

        public String getMessage() {
            return message;
        }

        @Override
        public boolean equals( Object o ) {
            if ( !( o instanceof Problem ) ) {
                return false;
            }
            Problem p = (Problem) o;
            return offset == p.offset && length == p.length && message.equals( p.message );
        }

        @Override
        public int hashCode() {
            return Objects.hash( offset, length, message );
        }

        @Override
        public String toString() {
            return offset + "+" + length + ": " + message;
        }
    }

    private SpecChecker() {
    }

    /**
     * @param text the text of an editor
     * @param content what the text is
     * @param context the package the text belongs to; without it only the syntax is checked
     * @return the errors, in the order found; empty if there are none or the text has no
     *         specification
     */
    public static List<Problem> check( String text, CodeEditor.Content content, SpecContext context ) {
        boolean statements = content == CodeEditor.Content.SPEC_STATEMENTS;
        if ( !statements && !text.contains( SpecTokenMaker.SPEC_START ) ) {
            return List.of();
        }
        Source source = statements ? new Source( text, STATEMENTS_PREFIX, STATEMENTS_SUFFIX ) : new Source( text, "", "" );

        SyntaxErrors syntaxErrors = new SyntaxErrors( source );
        CheckingLexer lexer = new CheckingLexer( new ANTLRInputStream( source.parsed ) );
        lexer.removeErrorListeners();
        SpecificationLanguageParser parser = new SpecificationLanguageParser( new CommonTokenStream( lexer ) );
        parser.removeErrorListeners();
        parser.addErrorListener( syntaxErrors );
        SpecificationLanguageParser.MetaInterfaceContext tree = parser.metaInterface();
        Problem unreadable = lexer.problem( source );
        if ( unreadable != null ) {
            // the parser's errors from there on only say that the text ended
            List<Problem> problems = new ArrayList<>();
            syntaxErrors.problems.stream().filter( p -> p.getOffset() < unreadable.getOffset() ).forEach( problems::add );
            problems.add( unreadable );
            return problems;
        }
        if ( !syntaxErrors.problems.isEmpty() ) {
            return syntaxErrors.problems;
        }
        // The extended specification of a scheme is only meaningful inside the scheme's
        // generated specification, so only its syntax is checked
        if ( context == null || statements ) {
            return List.of();
        }

        TrackingWalker walker = new TrackingWalker();
        try {
            walker.walk( new SpecificationLanguageListenerImpl( context.newLoader(), null ), tree );
            return List.of();
        } catch ( SpecParseException | IllegalStateException e ) {
            return List.of( source.problemAt( walker.current(), messageOf( e ) ) );
        } catch ( StackOverflowError e ) {
            return List.of( source.problemAt( walker.current(),
                    "The specification uses itself, directly or through other classes" ) );
        } catch ( RuntimeException e ) {
            // the parser failed on input it does not expect: synthesis will report it
            logger.debug( "Checking the specification failed", e );
            return List.of();
        }
    }

    private static String messageOf( RuntimeException e ) {
        String message = e.getMessage() != null ? e.getMessage().trim() : e.getClass().getSimpleName();
        SpecParseException spe = e instanceof SpecParseException ? (SpecParseException) e : null;
        if ( message.contains( "\n" ) ) {
            // a syntax error in a component: the source line, a marker under the token, the message
            String[] lines = message.split( "\n" );
            message = SyntaxErrors.shorten( lines[lines.length - 1].trim() );
            if ( spe != null && spe.getLine() != null ) {
                message += " (line " + spe.getLine() + ")";
            }
        }
        if ( e instanceof UnknownVariableException && !message.contains( " " ) ) {
            message = "Variable " + message + " is not declared";
        }
        if ( spe != null && spe.getMetaClass() != null && !message.contains( spe.getMetaClass() ) ) {
            message = "In " + spe.getMetaClass() + ": " + message;
        }
        return message;
    }

    /** The text as parsed, and how its offsets map back to the editor's. */
    private static final class Source {

        final String text;
        final String parsed;
        final int shift;

        Source( String text, String prefix, String suffix ) {
            this.text = text;
            this.parsed = prefix + text + suffix;
            this.shift = prefix.length();
        }

        /** A problem at {@code parsed[start, stop]}, clamped to the editor's text. */
        Problem problem( int start, int stop, String message ) {
            int from = Math.max( 0, Math.min( start - shift, text.length() - 1 ) );
            int to = Math.max( from, Math.min( stop - shift, text.length() - 1 ) );
            return new Problem( Math.max( from, 0 ), Math.max( 1, to - from + 1 ), message );
        }

        /** A problem on the first line of a rule. */
        Problem problemAt( ParserRuleContext ctx, String message ) {
            if ( ctx == null || ctx.getStart() == null ) {
                int start = parsed.indexOf( SpecTokenMaker.SPEC_START );
                return problem( start, start + 2, message );
            }
            int start = ctx.getStart().getStartIndex();
            int stop = ctx.getStop() != null && ctx.getStop().getStopIndex() >= start
                    ? ctx.getStop().getStopIndex() : ctx.getStart().getStopIndex();
            int lineEnd = parsed.indexOf( '\n', start );
            if ( lineEnd >= 0 && lineEnd <= stop ) {
                stop = lineEnd - 1;
            }
            return problem( start, stop, message );
        }

        /** The offset in {@link #parsed} of a 1-based line and 0-based column. */
        int offsetOf( int line, int column ) {
            int offset = 0;
            for ( int l = 1; l < line && offset >= 0; l++ ) {
                offset = parsed.indexOf( '\n', offset ) + 1;
            }
            return Math.max( 0, offset ) + column;
        }
    }

    private static final class SyntaxErrors extends BaseErrorListener {

        final List<Problem> problems = new ArrayList<>();
        private final Source source;

        SyntaxErrors( Source source ) {
            this.source = source;
        }

        @Override
        public void syntaxError( Recognizer<?, ?> recognizer, Object offendingSymbol, int line,
                int charPositionInLine, String msg, RecognitionException e ) {
            if ( problems.size() >= MAX_SYNTAX_ERRORS ) {
                return;
            }
            Problem problem;
            if ( offendingSymbol instanceof Token && ( (Token) offendingSymbol ).getStartIndex() >= 0 ) {
                Token token = (Token) offendingSymbol;
                int stop = token.getType() == Token.EOF ? token.getStartIndex() : token.getStopIndex();
                problem = source.problem( token.getStartIndex(), stop, shorten( msg ) );
            } else {
                int offset = source.offsetOf( line, charPositionInLine );
                problem = source.problem( offset, offset, shorten( msg ) );
            }
            if ( !problems.contains( problem ) ) {
                problems.add( problem );
            }
        }

        /** ANTLR lists every token it would accept; past a few, the list does not help. */
        private static String shorten( String msg ) {
            int expecting = msg.indexOf( " expecting {" );
            if ( expecting >= 0 && msg.indexOf( ',', expecting ) >= 0
                    && msg.substring( expecting ).split( "," ).length > 5 ) {
                return msg.substring( 0, expecting );
            }
            return msg;
        }
    }

    /**
     * The lexer of the loader, noting where it fails inside the specification. On a character
     * that starts no token, such as the {@code #} of {@code double x#;}, the grammar's rule for
     * the Java before a specification reads on to the end of the text, so the parser only
     * finds that the text ended there; the error belongs at the character. The Java after the
     * specification is not for this lexer to read, so it is ignored there.
     */
    private static final class CheckingLexer extends SpecificationLanguageLexer {

        private int specStart = -1; // just after the start marker
        private int specEnd = -1; // at the end marker
        private int failedAt = -1; // where the first token the lexer could not read starts

        CheckingLexer( CharStream input ) {
            super( input );
        }

        /** The grammar skips the Java up to the start marker, and from the end marker on. */
        @Override
        public void skip() {
            super.skip();
            String text = getText();
            if ( specStart < 0 && text.endsWith( SpecTokenMaker.SPEC_START ) ) {
                specStart = getCharIndex();
            } else if ( specStart >= 0 && specEnd < 0 && text.startsWith( SpecTokenMaker.SPEC_END ) ) {
                specEnd = _tokenStartCharIndex;
            }
        }

        @Override
        public void notifyListeners( LexerNoViableAltException e ) {
            if ( failedAt < 0 ) {
                failedAt = _tokenStartCharIndex;
            }
        }

        /** The character the lexer could not read inside the specification, or null. */
        Problem problem( Source source ) {
            int end = specEnd >= 0 ? specEnd : source.parsed.length();
            if ( specStart < 0 || failedAt < specStart || failedAt >= end ) {
                return null;
            }
            char c = source.parsed.charAt( failedAt );
            String message = c == '"' ? "Invalid string literal"
                    : c == '\'' ? "Invalid character literal" : "Unexpected '" + c + "'";
            return source.problem( failedAt, failedAt, message );
        }
    }

    /** Walks a parse tree remembering the innermost rule it is in, to locate an exception. */
    private static final class TrackingWalker extends ParseTreeWalker {

        private final Deque<ParserRuleContext> rules = new ArrayDeque<>();

        ParserRuleContext current() {
            return rules.peek();
        }

        @Override
        protected void enterRule( ParseTreeListener listener, RuleNode r ) {
            rules.push( (ParserRuleContext) r.getRuleContext() );
            super.enterRule( listener, r );
        }

        @Override
        protected void exitRule( ParseTreeListener listener, RuleNode r ) {
            super.exitRule( listener, r );
            rules.pop();
        }
    }
}
