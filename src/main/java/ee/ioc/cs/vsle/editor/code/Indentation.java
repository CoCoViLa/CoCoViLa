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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.swing.text.Segment;

import org.fife.ui.rsyntaxtextarea.Token;
import org.fife.ui.rsyntaxtextarea.TokenTypes;

/**
 * How a text is indented: with tabs or with spaces, and how many columns a level takes. Package
 * sources are indented either way, so the editor indents as the text it holds does.
 * <p>
 * {@link #correct} indents lines again by how deeply their code is nested, in Java and in
 * specifications alike, reading the text as the editor highlights it, so that brackets in strings
 * and comments do not count. It changes only the whitespace at the start of lines.
 */
final class Indentation {

    /** The columns of a tab, and of a level when the text tells nothing. */
    static final int DEFAULT_TAB_SIZE = 4;

    /** Tabs of {@link #DEFAULT_TAB_SIZE} columns: for a text that is not indented yet. */
    static final Indentation DEFAULT = new Indentation( false, DEFAULT_TAB_SIZE, DEFAULT_TAB_SIZE );

    private final boolean spaces;
    private final int width;
    private final int tabSize;

    /**
     * @param spaces whether a level is spaces rather than a tab
     * @param width the columns of a level
     * @param tabSize the columns of a tab
     */
    Indentation( boolean spaces, int width, int tabSize ) {
        this.spaces = spaces;
        this.width = width;
        this.tabSize = tabSize;
    }

    /**
     * How {@code text} is indented: with spaces if more of its indented lines start with spaces
     * than with a tab, a level then being how much further in a line usually is than a line
     * ending with an opening brace before it ({@link #DEFAULT_TAB_SIZE} if as usual as any
     * other). Lines that go on a block comment (" * ...") tell nothing, as they start with a space
     * in any text.
     */
    static Indentation of( String text ) {
        int tabLines = 0;
        int spaceLines = 0;
        boolean anyTab = false;
        Map<Integer, Integer> steps = new HashMap<>();
        int afterBrace = -1; // the columns of the line before, if it ends with a brace and has no tab
        for ( String line : text.split( "\n", -1 ) ) {
            int indent = leadingWhitespace( line );
            if ( indent == line.length() || line.charAt( indent ) == '*' ) {
                continue; // blank, or going on a comment
            }
            String whitespace = line.substring( 0, indent );
            boolean tab = whitespace.indexOf( '\t' ) >= 0;
            anyTab |= tab;
            if ( whitespace.startsWith( "\t" ) ) {
                tabLines++;
            } else if ( indent >= 2 ) {
                spaceLines++;
            }
            if ( afterBrace >= 0 && !tab && indent > afterBrace && indent - afterBrace <= 8 ) {
                steps.merge( indent - afterBrace, 1, Integer::sum );
            }
            afterBrace = !tab && line.trim().endsWith( "{" ) ? indent : -1;
        }
        if ( spaceLines <= tabLines ) {
            return DEFAULT;
        }
        int width = DEFAULT_TAB_SIZE;
        int count = steps.getOrDefault( DEFAULT_TAB_SIZE, 0 );
        for ( Map.Entry<Integer, Integer> step : steps.entrySet() ) {
            if ( step.getKey() >= 2 && step.getValue() > count ) {
                width = step.getKey();
                count = step.getValue();
            }
        }
        // a text with tabs in it keeps showing them as wide as before
        return new Indentation( true, width, anyTab ? DEFAULT_TAB_SIZE : width );
    }

    /** Whether a level is spaces rather than a tab. */
    boolean usesSpaces() {
        return spaces;
    }

    /** The columns of a level. */
    int getWidth() {
        return width;
    }

    /** The columns of a tab. */
    int getTabSize() {
        return tabSize;
    }

    /** Whitespace taking {@code columns} columns, in this indentation. */
    String whitespace( int columns ) {
        if ( spaces ) {
            return " ".repeat( columns );
        }
        return "\t".repeat( columns / tabSize ) + " ".repeat( columns % tabSize );
    }

    /** The columns that {@code length} chars of whitespace from {@code start} take. */
    private int columns( char[] chars, int start, int length ) {
        int columns = 0;
        for ( int i = start; i < start + length; i++ ) {
            columns = chars[i] == '\t' ? ( columns / tabSize + 1 ) * tabSize : columns + 1;
        }
        return columns;
    }

    private static int leadingWhitespace( String line ) {
        int i = 0;
        while ( i < line.length() && ( line.charAt( i ) == ' ' || line.charAt( i ) == '\t' ) ) {
            i++;
        }
        return i;
    }

    /** A line whose indentation changes: the whitespace at its start becomes {@link #whitespace}. */
    static final class Change {

        final int line;
        final int oldLength;
        final String whitespace;

        Change( int line, int oldLength, String whitespace ) {
            this.line = line;
            this.oldLength = oldLength;
            this.whitespace = whitespace;
        }

        @Override
        public String toString() {
            return "line " + line + ": " + oldLength + " -> '" + whitespace.replace( "\t", "\\t" ) + "'";
        }
    }

    /**
     * A bracket not closed yet: the columns of the line it belongs to, and how many more the
     * lines inside it take.
     */
    private static final class Open {

        final char bracket;
        final int indent;
        final int inner;
        /** How far in the lines are of the {@code if}s in it that have no {@code else} yet, the last first. */
        final Deque<Integer> ifs = new ArrayDeque<>();
        /** The same for the {@code do}s that have no {@code while} yet. */
        final Deque<Integer> dos = new ArrayDeque<>();
        /** How far in the line is of the last {@code try} in it, which any {@code catch} or {@code finally} is of. */
        int lastTry = -1;
        /** Whether these are the parentheses of an annotation. */
        boolean annotation;
        /** The line it opens on. */
        int line = -1;

        Open( char bracket, int indent, int inner ) {
            this.bracket = bracket;
            this.indent = indent;
            this.inner = inner;
        }
    }

    /** What the indentation of a line depends on in the line after it. */
    private static final class CodeLine {

        String last = "";
        boolean lastInSpecification;
        /** Whether the line ends with an annotation, so the declaration it annotates comes next. */
        boolean annotation;
        /** Whether it is a {@code case} or {@code default} label, or a statement's label. */
        boolean label;
        /** Whether it starts an {@code if}, {@code for} or {@code while}, after any {@code } else}. */
        boolean control;
        int indent;
    }

    /**
     * The changes that indent lines {@code firstLine} to {@code lastLine} (0-based) of {@code text}
     * by how deeply their code is nested. Lines above the range are read as they are, so that the
     * range fits in with them.
     * <ul>
     * <li>A line is one level in from the line that opened the brace it is in, and a line that
     * starts with closing brackets lines up with the line that opened the first of them.</li>
     * <li>Inside parentheses or brackets left open, lines are two levels in.</li>
     * <li>A statement going on to the next line goes on two levels in; the body of an
     * {@code if}, {@code for}, {@code while}, {@code else}, {@code do} or switch rule without
     * braces one level in. In a specification, a line ending with a comma goes on too.</li>
     * <li>{@code case} and {@code default} labels line up with their {@code switch},
     * {@code else} with its {@code if}, the nearest one before it with no {@code else},
     * {@code catch} and {@code finally} with their {@code try}, and the {@code while} of a
     * {@code do} with it.</li>
     * <li>The statements of a specification are as far in from {@code specification} as its
     * first statement is, or out: packages are written several ways. A specification with no
     * statements yet gets them one level in. After a {@code /*@} on a line of its own, the next
     * line stays as far in from it as it is.</li>
     * <li>Line comments in the first column, usually code commented out, stay there.</li>
     * <li>A line going on a block comment that starts with {@code *} lines up the {@code *}
     * under the comment's first one; other lines in comments stay as they are, and lines in text
     * blocks, since how far in they are is part of the string. Blank lines stay as they are.</li>
     * </ul>
     */
    List<Change> correct( String text, int firstLine, int lastLine, CodeEditor.Content content ) {
        SpecTokenMaker tokenMaker = content == CodeEditor.Content.SPEC_STATEMENTS ? new SpecTokenMaker.Statements()
                : new SpecTokenMaker();
        char[] chars = text.toCharArray();
        List<Change> changes = new ArrayList<>();
        Deque<Open> open = new ArrayDeque<>();
        Open outside = new Open( '{', 0, 0 ); // the ifs outside any bracket
        int state = TokenTypes.NULL;
        CodeLine previous = null;
        int statementIndent = 0;
        boolean statementControl = false;
        int markerIndent = -1; // a /*@ on a line of its own just before: its columns, before and after
        int markerActual = 0;
        int commentIndent = 0;
        int start = 0;
        for ( int line = 0; line <= lastLine && start <= chars.length; line++ ) {
            int end = text.indexOf( '\n', start );
            if ( end < 0 ) {
                end = chars.length;
            }
            List<String> code = new ArrayList<>();
            List<Integer> codeTypes = new ArrayList<>();
            boolean lastInSpecification = false;
            String firstPiece = null;
            int firstType = TokenTypes.NULL;
            boolean opensComment = false;
            boolean inTextBlock = state == TokenTypes.LITERAL_STRING_DOUBLE_QUOTE; // no other string goes on
            for ( Token t = tokenMaker.getTokenList( new Segment( chars, start, end - start ), state, start );
                    t != null; t = t.getNextToken() ) {
                state = t.getType();
                if ( !t.isPaintable() || t.getType() == TokenTypes.WHITESPACE ) {
                    continue;
                }
                String lexeme = t.getLexeme();
                if ( firstPiece == null ) {
                    firstPiece = lexeme;
                    firstType = t.getType();
                }
                if ( isComment( t.getType() ) ) {
                    opensComment |= lexeme.startsWith( "/*" );
                } else if ( t.getType() != TokenTypes.MARKUP_TAG_DELIMITER ) {
                    code.add( lexeme );
                    codeTypes.add( t.getType() );
                    lastInSpecification = content == CodeEditor.Content.SPEC_STATEMENTS
                            || t.getLanguageIndex() == SpecTokenMaker.SPEC_LANGUAGE;
                }
            }

            int whitespace = 0;
            while ( start + whitespace < end && ( chars[start + whitespace] == ' ' || chars[start + whitespace] == '\t' ) ) {
                whitespace++;
            }
            int actual = columns( chars, start, whitespace );
            boolean inRange = line >= firstLine;
            int target = actual;
            boolean keep = false;

            if ( firstPiece == null ) {
                keep = true; // blank
            } else if ( whitespace == 0 && firstPiece.startsWith( "//" ) ) {
                keep = true; // commented out
            } else {
                boolean commentGoesOn = isComment( firstType ) && !firstPiece.startsWith( "/*" )
                        && !firstPiece.startsWith( "//" );
                int leadingClosers = 0;
                while ( leadingClosers < code.size() && codeTypes.get( leadingClosers ) == TokenTypes.SEPARATOR
                        && ")]}".contains( code.get( leadingClosers ) ) ) {
                    leadingClosers++;
                }
                Open top = open.peek();
                boolean inBlock = top == null || top.bracket == '{';
                boolean continuation = false;
                boolean closedAnnotation = false; // the last piece of the line closed an annotation's parentheses
                if ( leadingClosers > 0 ) {
                    Open first = null;
                    for ( int i = 0; i < leadingClosers && !open.isEmpty(); i++ ) {
                        Open closed = open.pop();
                        first = first == null ? closed : first;
                        closedAnnotation = closed.annotation;
                    }
                    target = first == null ? 0 : first.indent;
                } else if ( !inBlock ) {
                    target = top.indent + top.inner;
                } else if ( markerIndent >= 0 ) {
                    target = markerIndent + actual - markerActual;
                } else if ( isKeyword( code, codeTypes, 0, "else" ) && !( top == null ? outside : top ).ifs.isEmpty() ) {
                    target = ( top == null ? outside : top ).ifs.peek();
                } else if ( ( isKeyword( code, codeTypes, 0, "catch" ) || isKeyword( code, codeTypes, 0, "finally" ) )
                        && ( top == null ? outside : top ).lastTry >= 0 ) {
                    target = ( top == null ? outside : top ).lastTry;
                } else if ( endsDo( code, codeTypes, 0, previous ) && !( top == null ? outside : top ).dos.isEmpty() ) {
                    target = ( top == null ? outside : top ).dos.peek();
                } else if ( isLabel( code ) ) {
                    target = top == null ? 0 : top.indent;
                } else if ( previous != null && goesOn( previous ) && !code.isEmpty() && code.get( 0 ).equals( "{" )
                        && ( isControl( previous ) || statementControl && previous.last.equals( ")" ) ) ) {
                    target = isControl( previous ) ? previous.indent : statementIndent; // the body's brace on a line of its own
                } else if ( previous != null && goesOn( previous ) && ( code.isEmpty() || !code.get( 0 ).equals( "{" ) ) ) {
                    if ( isControl( previous ) ) {
                        target = previous.indent + width; // the body is a statement of its own
                    } else if ( statementControl && previous.last.equals( ")" ) ) {
                        target = statementIndent + width; // after a head that took several lines
                    } else {
                        continuation = true;
                        target = statementIndent + 2 * width;
                    }
                } else {
                    target = top == null ? 0 : top.indent + top.inner;
                }
                target = Math.max( 0, target ); // a specification's statements may be out from it
                int indent = inRange ? target : actual;
                // a line going on a comment or a text block is placed by it, but code after the
                // comment's end or the closing quotes still counts
                if ( commentGoesOn ) {
                    indent = target; // where that code would be
                    if ( chars[start + whitespace] == '*' ) {
                        target = commentIndent + 1;
                    } else {
                        keep = true;
                        target = actual;
                    }
                } else if ( inTextBlock ) {
                    keep = true;
                    target = actual;
                    indent = actual;
                }
                if ( inBlock && !continuation && !code.isEmpty() ) {
                    statementIndent = indent;
                    statementControl = startsControl( code );
                }
                for ( int i = leadingClosers; i < code.size(); i++ ) {
                    closedAnnotation = false;
                    Open here = open.isEmpty() ? outside : open.peek();
                    if ( isKeyword( code, codeTypes, i, "if" ) ) {
                        here.ifs.push( indent );
                    } else if ( isKeyword( code, codeTypes, i, "else" ) && !here.ifs.isEmpty() ) {
                        here.ifs.pop();
                    } else if ( isKeyword( code, codeTypes, i, "do" ) ) {
                        here.dos.push( indent );
                    } else if ( endsDo( code, codeTypes, i, previous ) && !here.dos.isEmpty() ) {
                        here.dos.pop();
                    } else if ( isKeyword( code, codeTypes, i, "try" ) ) {
                        here.lastTry = indent;
                    }
                    if ( codeTypes.get( i ) != TokenTypes.SEPARATOR ) {
                        continue;
                    }
                    char bracket = code.get( i ).charAt( 0 );
                    if ( bracket == '{' ) {
                        // a block belongs to its statement, unless it is in parentheses (a lambda
                        // or an anonymous class in the arguments of a call)
                        Open inside = open.peek();
                        boolean atBlockLevel = inside == null || inside.bracket == '{';
                        boolean specification = !code.isEmpty() && code.get( 0 ).equals( "specification" );
                        int inner = specification ? statementsIn( text, end, actual ) : width;
                        int blockIndent = !atBlockLevel ? indent
                                : inside != null && inside.line == line ? inside.indent + inside.inner // in a block opened before on the line
                                : statementIndent;
                        Open block = new Open( bracket, blockIndent, inner );
                        block.line = line;
                        open.push( block );
                    } else if ( bracket == '(' || bracket == '[' ) {
                        Open parentheses = new Open( bracket, indent, 2 * width );
                        parentheses.annotation = i > 0 && codeTypes.get( i - 1 ) == TokenTypes.ANNOTATION;
                        open.push( parentheses );
                    } else if ( !open.isEmpty() ) {
                        closedAnnotation = open.pop().annotation;
                    }
                }
                if ( !code.isEmpty() ) {
                    previous = new CodeLine();
                    previous.last = code.get( code.size() - 1 );
                    previous.lastInSpecification = lastInSpecification;
                    previous.annotation = codeTypes.get( code.size() - 1 ) == TokenTypes.ANNOTATION || closedAnnotation;
                    previous.label = isLabel( code )
                            || !continuation && code.size() == 2 && code.get( 1 ).equals( ":" ); // not a ? b : c
                    previous.control = startsControl( code );
                    previous.indent = indent;
                }
            }
            if ( opensComment ) {
                commentIndent = inRange ? target : actual;
            }
            if ( firstPiece != null ) {
                boolean markerOnly = code.isEmpty() && firstType == TokenTypes.MARKUP_TAG_DELIMITER
                        && firstPiece.startsWith( "/*@" );
                markerIndent = markerOnly ? ( inRange ? target : actual ) : -1;
                markerActual = actual;
            }
            if ( inRange && !keep ) {
                String wanted = whitespace( target );
                if ( !wanted.equals( new String( chars, start, whitespace ) ) ) {
                    changes.add( new Change( line, whitespace, wanted ) );
                }
            }
            start = end + 1;
        }
        return changes;
    }

    /**
     * How many columns further in than a specification's header, which ends at {@code from} and
     * is {@code headerColumns} in, its first statement is (fewer than none if it is further out),
     * or a level if there is no statement yet.
     */
    private int statementsIn( String text, int from, int headerColumns ) {
        char[] chars = text.toCharArray();
        int start = from + 1;
        while ( start < chars.length ) {
            int end = text.indexOf( '\n', start );
            if ( end < 0 ) {
                end = chars.length;
            }
            int whitespace = 0;
            while ( start + whitespace < end && ( chars[start + whitespace] == ' ' || chars[start + whitespace] == '\t' ) ) {
                whitespace++;
            }
            String rest = text.substring( start + whitespace, end );
            if ( !rest.isEmpty() && !rest.startsWith( "//" ) ) {
                return rest.startsWith( "}" ) ? width : columns( chars, start, whitespace ) - headerColumns;
            }
            start = end + 1;
        }
        return width;
    }

    /** Whether a statement starts with {@code if}, {@code for} or {@code while}, after any {@code } else}. */
    private static boolean startsControl( List<String> code ) {
        for ( String piece : code ) {
            if ( !piece.equals( "}" ) && !piece.equals( "else" ) ) {
                return piece.equals( "if" ) || piece.equals( "for" ) || piece.equals( "while" );
            }
        }
        return false;
    }

    /**
     * Whether a {@code while} at piece {@code i} would end a {@code do} left open in the same
     * block: it comes after a statement, the body of the {@code do}, and not after the head of a
     * statement it is the body of. {@code previous} is the line before.
     */
    private static boolean endsDo( List<String> code, List<Integer> types, int i, CodeLine previous ) {
        if ( !isKeyword( code, types, i, "while" ) ) {
            return false;
        }
        return i > 0 ? code.get( i - 1 ).equals( ";" ) || code.get( i - 1 ).equals( "}" )
                : previous == null || !goesOn( previous );
    }

    private static boolean isKeyword( List<String> code, List<Integer> types, int i, String keyword ) {
        int type = i < code.size() ? types.get( i ) : TokenTypes.NULL;
        return ( type == TokenTypes.RESERVED_WORD || type == TokenTypes.RESERVED_WORD_2 ) && code.get( i ).equals( keyword );
    }

    private static boolean isComment( int type ) {
        return type >= TokenTypes.COMMENT_EOL && type <= TokenTypes.COMMENT_MARKUP;
    }

    /** {@code case ...:} or {@code default:}, or the same with {@code ->}. */
    private static boolean isLabel( List<String> code ) {
        if ( code.isEmpty() ) {
            return false;
        }
        if ( code.get( 0 ).equals( "case" ) ) {
            return true;
        }
        return code.get( 0 ).equals( "default" ) && code.size() > 1
                && ( code.get( 1 ).equals( ":" ) || code.get( 1 ).startsWith( "->" ) || code.get( 1 ).equals( "-" ) );
    }

    /** Whether the statement of a line goes on in the next line. */
    private static boolean goesOn( CodeLine line ) {
        if ( line.annotation ) {
            return false;
        }
        switch ( line.last ) {
        case ",":
            // a list goes on in an enum or an array, a statement in a specification
            return line.lastInSpecification;
        case ":":
            return !line.label; // or a conditional expression goes on
        case ";":
        case "{":
        case "}":
            return false;
        default:
            return true;
        }
    }

    /** The head of an {@code if}, {@code for}, {@code while}, {@code else} or {@code do} without a brace. */
    private static boolean isControl( CodeLine line ) {
        if ( line.last.equals( "else" ) || line.last.equals( "do" ) ) {
            return true; // also after an if with its body on the line
        }
        if ( line.label && ( line.last.equals( "->" ) || line.last.equals( ">" ) ) ) {
            return true; // a switch rule's body on the next line
        }
        return line.control && line.last.equals( ")" );
    }
}
