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

import java.util.Set;

import javax.swing.Action;
import javax.swing.text.Segment;

import org.fife.ui.rsyntaxtextarea.Token;
import org.fife.ui.rsyntaxtextarea.TokenMakerBase;
import org.fife.ui.rsyntaxtextarea.TokenTypes;
import org.fife.ui.rsyntaxtextarea.modes.JavaTokenMaker;

/**
 * Highlights Java source with embedded specifications, the {@code /*@ ... @*}{@code /} blocks
 * of package classes. Java outside the blocks is left to RSyntaxTextArea's own
 * {@link JavaTokenMaker}; the specification language is tokenized here.
 * <p>
 * Specification tokens get language index {@link #SPEC_LANGUAGE}, so the text area paints
 * them on its secondary language background. A line that ends inside a specification
 * ends with a zero-length token of an internal (negative) type, which tells the next
 * line where to start.
 *
 * @see Statements
 */
public class SpecTokenMaker extends TokenMakerBase {

    /** The language index of specification tokens. */
    public static final int SPEC_LANGUAGE = 1;

    /** Line state: inside a specification. */
    static final int INTERNAL_IN_SPEC = -0x5c01;
    /** Line state: inside a multi-line comment within a specification. */
    static final int INTERNAL_IN_SPEC_COMMENT = -0x5c02;

    /** Whether a line whose last token has this type ends inside a specification. */
    static boolean isInSpecification( int lastTokenType ) {
        return lastTokenType == INTERNAL_IN_SPEC || lastTokenType == INTERNAL_IN_SPEC_COMMENT;
    }

    static final String SPEC_START = "/*@";
    static final String SPEC_END = "@*/";

    /** Words with a meaning of their own in the specification language. */
    static final Set<String> KEYWORDS = Set.of(
            "specification", "super", "alias", "const", "static", "void", "new", "null" );
    static final Set<String> PRIMITIVE_TYPES = Set.of(
            "boolean", "byte", "char", "short", "int", "long", "float", "double" );

    private final JavaTokenMaker java = new JavaTokenMaker();
    private final boolean statementsOnly;

    // Context for telling types and method names from variables, reset on every line
    private char previousSignificant;
    private boolean typeExpected;
    private boolean inSuperList;

    public SpecTokenMaker() {
        this( false );
    }

    SpecTokenMaker( boolean statementsOnly ) {
        this.statementsOnly = statementsOnly;
    }

    /**
     * Highlights text that is all specification statements, without a surrounding class:
     * a scheme's extended specification.
     */
    public static class Statements extends SpecTokenMaker {
        public Statements() {
            super( true );
        }
    }

    @Override
    public Token getTokenList( Segment text, int initialTokenType, int startOffset ) {
        resetTokenList();
        setLanguageIndex( 0 );
        previousSignificant = 0;
        typeExpected = false;
        inSuperList = false;

        char[] array = text.array;
        int end = text.offset + text.count;
        // the document offset of array[i] is i + shift
        int shift = startOffset - text.offset;

        int state = initialTokenType;
        if ( statementsOnly && state == TokenTypes.NULL ) {
            state = INTERNAL_IN_SPEC;
        }
        int pos = text.offset;

        while ( true ) {
            if ( state == INTERNAL_IN_SPEC || state == INTERNAL_IN_SPEC_COMMENT ) {
                setLanguageIndex( SPEC_LANGUAGE );
                int[] next = scanSpecification( array, pos, end, shift, state );
                pos = next[0];
                state = next[1];
                if ( state != TokenTypes.NULL ) { // the line ends inside the specification
                    addToken( array, end, end - 1, state, end + shift );
                    return firstToken;
                }
                setLanguageIndex( 0 );
            }

            int specStart = scanJava( array, pos, end, shift, state );
            if ( specStart < 0 ) {
                return firstToken;
            }
            setLanguageIndex( SPEC_LANGUAGE );
            addToken( array, specStart, specStart + 2, TokenTypes.MARKUP_TAG_DELIMITER, specStart + shift );
            pos = specStart + SPEC_START.length();
            state = INTERNAL_IN_SPEC;
        }
    }

    /**
     * Copies the Java tokens of {@code array[pos, end)} to the token list, up to the start
     * of a specification.
     *
     * @return the array index where a specification starts, or -1 if the line ends first
     */
    private int scanJava( char[] array, int pos, int end, int shift, int state ) {
        int javaState = state < 0 ? TokenTypes.NULL : state;
        Token t = java.getTokenList( new Segment( array, pos, end - pos ), javaState, pos + shift );
        for ( ; t != null; t = t.getNextToken() ) {
            int type = t.getType();
            int start = t.getTextOffset();
            boolean continuesComment = javaState == TokenTypes.COMMENT_MULTILINE && start == pos;
            if ( !statementsOnly && type == TokenTypes.COMMENT_MULTILINE && !continuesComment
                    && t.length() >= SPEC_START.length() && startsWith( array, start, end, SPEC_START ) ) {
                return start;
            }
            if ( type == TokenTypes.NULL ) {
                addNullToken();
            } else {
                addToken( array, start, start + t.length() - 1, type, t.getOffset(), t.isHyperlink() );
            }
        }
        return -1;
    }

    /**
     * Adds the specification tokens of {@code array[pos, end)}.
     *
     * @return the array index where the scan stopped and the state there: {@link TokenTypes#NULL}
     *         if the specification ended (the scan stopped after its end marker), otherwise the
     *         internal state the line ends in
     */
    private int[] scanSpecification( char[] array, int pos, int end, int shift, int state ) {
        int i = pos;
        while ( i < end ) {
            if ( state == INTERNAL_IN_SPEC_COMMENT ) {
                int close = indexOf( array, i, end, "*/" );
                int stop = close < 0 ? end : close + 2;
                addToken( array, i, stop - 1, TokenTypes.COMMENT_MULTILINE, i + shift );
                i = stop;
                if ( close < 0 ) {
                    break;
                }
                state = INTERNAL_IN_SPEC;
                continue;
            }

            char c = array[i];
            char next = i + 1 < end ? array[i + 1] : 0;
            int j; // the end (exclusive) of the token starting at i
            int type;

            if ( Character.isWhitespace( c ) ) {
                j = i + 1;
                while ( j < end && Character.isWhitespace( array[j] ) ) {
                    j++;
                }
                addToken( array, i, j - 1, TokenTypes.WHITESPACE, i + shift );
                i = j;
                continue;
            }
            if ( !statementsOnly && startsWith( array, i, end, SPEC_END ) ) {
                addToken( array, i, i + 2, TokenTypes.MARKUP_TAG_DELIMITER, i + shift );
                return new int[] { i + SPEC_END.length(), TokenTypes.NULL };
            }
            if ( c == '/' && next == '/' ) {
                addToken( array, i, end - 1, TokenTypes.COMMENT_EOL, i + shift );
                i = end;
                break;
            }
            if ( c == '/' && next == '*' ) {
                int close = indexOf( array, i + 2, end, "*/" );
                int stop = close < 0 ? end : close + 2;
                addToken( array, i, stop - 1, TokenTypes.COMMENT_MULTILINE, i + shift );
                i = stop;
                if ( close < 0 ) {
                    state = INTERNAL_IN_SPEC_COMMENT;
                }
                continue;
            }

            if ( c == '"' || c == '\'' ) {
                j = endOfQuoted( array, i, end );
                type = c == '"' ? TokenTypes.LITERAL_STRING_DOUBLE_QUOTE : TokenTypes.LITERAL_CHAR;
            } else if ( Character.isDigit( c ) ) {
                j = endOfNumber( array, i, end );
                type = isFloat( array, i, j ) ? TokenTypes.LITERAL_NUMBER_FLOAT : TokenTypes.LITERAL_NUMBER_DECIMAL_INT;
            } else if ( c == '@' && Character.isJavaIdentifierStart( next ) ) {
                j = endOfIdentifier( array, i + 1, end );
                type = TokenTypes.ANNOTATION; // @table
            } else if ( Character.isJavaIdentifierStart( c ) ) {
                j = endOfIdentifier( array, i, end );
                type = classifyWord( new String( array, i, j - i ), array, j, end );
            } else if ( ( c == '-' && next == '>' ) || ( c == '|' && next == '-' ) ) {
                j = i + 2;
                type = TokenTypes.OPERATOR;
            } else if ( "(){}[]".indexOf( c ) >= 0 ) {
                j = i + 1;
                type = TokenTypes.SEPARATOR;
                if ( c == '{' ) {
                    inSuperList = false;
                    typeExpected = false;
                }
            } else if ( "=+-*/^<>!&|%?:~".indexOf( c ) >= 0 ) {
                j = i + 1;
                type = TokenTypes.OPERATOR;
            } else {
                // ; , . and anything unexpected: Java's token maker shows punctuation as plain text
                j = i + 1;
                type = TokenTypes.IDENTIFIER;
            }
            addToken( array, i, j - 1, type, i + shift );
            previousSignificant = array[j - 1];
            i = j;
        }
        return new int[] { i, state };
    }

    /**
     * Tells what a word is from the words around it on the line: a type is followed by the
     * name of the variable it declares, a realization method is alone in braces.
     */
    private int classifyWord( String word, char[] array, int after, int end ) {
        if ( KEYWORDS.contains( word ) ) {
            if ( word.equals( "super" ) ) {
                inSuperList = true;
            } else if ( word.equals( "specification" ) || word.equals( "new" ) ) {
                typeExpected = true;
            }
            return TokenTypes.RESERVED_WORD;
        }
        if ( PRIMITIVE_TYPES.contains( word ) ) {
            return TokenTypes.DATA_TYPE;
        }
        if ( word.equals( "true" ) || word.equals( "false" ) ) {
            return TokenTypes.LITERAL_BOOLEAN;
        }
        if ( typeExpected ) {
            typeExpected = false;
            return TokenTypes.DATA_TYPE;
        }
        if ( inSuperList ) {
            return TokenTypes.DATA_TYPE;
        }
        int k = skipWhitespace( array, after, end );
        if ( previousSignificant == '{' && k < end && array[k] == '}' ) {
            return TokenTypes.FUNCTION;
        }
        // skip array brackets: Type[] name
        while ( k < end && array[k] == '[' ) {
            int close = skipWhitespace( array, k + 1, end );
            if ( close >= end || array[close] != ']' ) {
                break;
            }
            k = skipWhitespace( array, close + 1, end );
        }
        if ( k < end && ( Character.isJavaIdentifierStart( array[k] ) || startsWith( array, k, end, "|-" ) ) ) {
            return TokenTypes.DATA_TYPE; // Type name, or the context of a subtask: [Type |- a -> b]
        }
        return TokenTypes.IDENTIFIER;
    }

    private static int endOfIdentifier( char[] array, int i, int end ) {
        int j = i + 1;
        while ( j < end && Character.isJavaIdentifierPart( array[j] ) ) {
            j++;
        }
        return j;
    }

    private static int endOfQuoted( char[] array, int i, int end ) {
        char quote = array[i];
        int j = i + 1;
        while ( j < end ) {
            char c = array[j++];
            if ( c == '\\' ) {
                j++;
            } else if ( c == quote ) {
                break;
            }
        }
        return Math.min( j, end );
    }

    private static int endOfNumber( char[] array, int i, int end ) {
        int j = i + 1;
        while ( j < end ) {
            char c = array[j];
            if ( Character.isLetterOrDigit( c ) || c == '_' ) {
                j++;
            } else if ( c == '.' && j + 1 < end && Character.isDigit( array[j + 1] ) ) {
                j++;
            } else if ( ( c == '+' || c == '-' ) && ( array[j - 1] == 'e' || array[j - 1] == 'E' )
                    && !isHex( array, i, j ) ) {
                j++;
            } else {
                break;
            }
        }
        return j;
    }

    private static boolean isHex( char[] array, int i, int end ) {
        return end - i > 1 && array[i] == '0' && ( array[i + 1] == 'x' || array[i + 1] == 'X' );
    }

    private static boolean isFloat( char[] array, int i, int end ) {
        if ( isHex( array, i, end ) ) {
            return false;
        }
        for ( int k = i; k < end; k++ ) {
            char c = array[k];
            if ( c == '.' || c == 'e' || c == 'E' || c == 'f' || c == 'F' || c == 'd' || c == 'D' ) {
                return true;
            }
        }
        return false;
    }

    private static int skipWhitespace( char[] array, int i, int end ) {
        while ( i < end && Character.isWhitespace( array[i] ) ) {
            i++;
        }
        return i;
    }

    private static boolean startsWith( char[] array, int i, int end, String s ) {
        if ( end - i < s.length() ) {
            return false;
        }
        for ( int k = 0; k < s.length(); k++ ) {
            if ( array[i + k] != s.charAt( k ) ) {
                return false;
            }
        }
        return true;
    }

    private static int indexOf( char[] array, int from, int end, String s ) {
        for ( int i = from; i <= end - s.length(); i++ ) {
            if ( startsWith( array, i, end, s ) ) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public String[] getLineCommentStartAndEnd( int languageIndex ) {
        return new String[] { "//", null };
    }

    @Override
    public boolean getCurlyBracesDenoteCodeBlocks( int languageIndex ) {
        return true;
    }

    @Override
    public String getBracketPairs() {
        return "{}()[]";
    }

    @Override
    public boolean getMarkOccurrencesOfTokenType( int type ) {
        return java.getMarkOccurrencesOfTokenType( type );
    }

    @Override
    public boolean getShouldIndentNextLineAfter( Token t ) {
        return java.getShouldIndentNextLineAfter( t );
    }

    @Override
    public Action getInsertBreakAction() {
        return java.getInsertBreakAction();
    }

    @Override
    public int getClosestStandardTokenTypeForInternalType( int type ) {
        switch ( type ) {
        case INTERNAL_IN_SPEC_COMMENT:
            return TokenTypes.COMMENT_MULTILINE;
        case INTERNAL_IN_SPEC:
            return TokenTypes.NULL;
        default:
            return type;
        }
    }
}
