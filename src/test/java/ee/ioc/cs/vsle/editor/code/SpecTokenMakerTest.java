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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;

import javax.swing.text.BadLocationException;

import org.fife.ui.rsyntaxtextarea.RSyntaxDocument;
import org.fife.ui.rsyntaxtextarea.SyntaxConstants;
import org.fife.ui.rsyntaxtextarea.Token;
import org.fife.ui.rsyntaxtextarea.TokenTypes;
import org.junit.jupiter.api.Test;

/**
 * Highlighting of package class sources with embedded specifications, and of plain
 * specification statements.
 */
public class SpecTokenMakerTest {

    private static final String CLASS_SOURCE = String.join( "\n",
            "public class Adder extends Base {",                          // 0
            "    /*@ specification Adder super Base, Other {",            // 1
            "        double x, y;",                                       // 2
            "        Port[] ports;",                                      // 3
            "        x, y -> z {add};",                                   // 4
            "        [a -> b], x -> c {calc};",                           // 5
            "        [Ctx |- p -> q] -> r {run};",                        // 6
            "        -> w {@table};",                                     // 7
            "        alias (double) all = (x, y);",                       // 8
            "        z = x + 2.5 * y;",                                   // 9
            "        s = \"a // b @*/\"; // trailing",                    // 10
            "        /* note",                                            // 11
            "           more */ int q;",                                  // 12
            "        n = new Counter(1);",                                // 13
            "    } @*/ void f() {}",                                      // 14
            "    /* plain */ String t = \"/*@\";",                        // 15
            "    /** doc */",                                             // 16
            "    /* a",                                                   // 17
            "       /*@ still a comment */",                              // 18
            "}" );                                                        // 19

    @Test
    public void javaOutsideTheSpecificationIsJava() throws Exception {
        RSyntaxDocument doc = document( new SpecTokenMaker(), CLASS_SOURCE );
        assertEquals( List.of( "RESERVED_WORD public", "RESERVED_WORD class", "IDENTIFIER Adder",
                "RESERVED_WORD extends", "IDENTIFIER Base", "SEPARATOR {" ), tokens( doc, 0, 0 ) );
        assertEquals( List.of( "COMMENT_MULTILINE /* plain */", "FUNCTION String", "IDENTIFIER t",
                "OPERATOR =", "LITERAL_STRING_DOUBLE_QUOTE \"/*@\"", "IDENTIFIER ;" ), tokens( doc, 15, 0 ) );
        assertEquals( List.of( "COMMENT_DOCUMENTATION /** doc */" ), tokens( doc, 16, 0 ) );
        // a specification marker inside an ordinary comment does not start a specification
        assertEquals( List.of( "COMMENT_MULTILINE        /*@ still a comment */" ), tokens( doc, 18, 0 ) );
        assertEquals( TokenTypes.NULL, doc.getLastTokenTypeOnLine( 18 ) );
    }

    @Test
    public void specificationHeaderStartsTheSpecification() throws Exception {
        RSyntaxDocument doc = document( new SpecTokenMaker(), CLASS_SOURCE );
        assertEquals( List.of( "MARKUP_TAG_DELIMITER /*@", "RESERVED_WORD specification", "DATA_TYPE Adder",
                "RESERVED_WORD super", "DATA_TYPE Base", "IDENTIFIER ,", "DATA_TYPE Other", "SEPARATOR {" ),
                tokens( doc, 1, SpecTokenMaker.SPEC_LANGUAGE ) );
        assertEquals( SpecTokenMaker.INTERNAL_IN_SPEC, doc.getLastTokenTypeOnLine( 1 ) );
    }

    @Test
    public void specificationStatements() throws Exception {
        RSyntaxDocument doc = document( new SpecTokenMaker(), CLASS_SOURCE );
        int spec = SpecTokenMaker.SPEC_LANGUAGE;
        assertEquals( List.of( "DATA_TYPE double", "IDENTIFIER x", "IDENTIFIER ,", "IDENTIFIER y", "IDENTIFIER ;" ),
                tokens( doc, 2, spec ) );
        assertEquals( List.of( "DATA_TYPE Port", "SEPARATOR [", "SEPARATOR ]", "IDENTIFIER ports", "IDENTIFIER ;" ),
                tokens( doc, 3, spec ) );
        assertEquals( List.of( "IDENTIFIER x", "IDENTIFIER ,", "IDENTIFIER y", "OPERATOR ->", "IDENTIFIER z",
                "SEPARATOR {", "FUNCTION add", "SEPARATOR }", "IDENTIFIER ;" ), tokens( doc, 4, spec ) );
        assertEquals( List.of( "SEPARATOR [", "IDENTIFIER a", "OPERATOR ->", "IDENTIFIER b", "SEPARATOR ]",
                "IDENTIFIER ,", "IDENTIFIER x", "OPERATOR ->", "IDENTIFIER c", "SEPARATOR {", "FUNCTION calc",
                "SEPARATOR }", "IDENTIFIER ;" ), tokens( doc, 5, spec ) );
        assertEquals( List.of( "SEPARATOR [", "DATA_TYPE Ctx", "OPERATOR |-", "IDENTIFIER p", "OPERATOR ->",
                "IDENTIFIER q", "SEPARATOR ]", "OPERATOR ->", "IDENTIFIER r", "SEPARATOR {", "FUNCTION run",
                "SEPARATOR }", "IDENTIFIER ;" ), tokens( doc, 6, spec ) );
        assertEquals( List.of( "OPERATOR ->", "IDENTIFIER w", "SEPARATOR {", "ANNOTATION @table", "SEPARATOR }",
                "IDENTIFIER ;" ), tokens( doc, 7, spec ) );
        assertEquals( List.of( "RESERVED_WORD alias", "SEPARATOR (", "DATA_TYPE double", "SEPARATOR )",
                "IDENTIFIER all", "OPERATOR =", "SEPARATOR (", "IDENTIFIER x", "IDENTIFIER ,", "IDENTIFIER y",
                "SEPARATOR )", "IDENTIFIER ;" ), tokens( doc, 8, spec ) );
        assertEquals( List.of( "IDENTIFIER z", "OPERATOR =", "IDENTIFIER x", "OPERATOR +",
                "LITERAL_NUMBER_FLOAT 2.5", "OPERATOR *", "IDENTIFIER y", "IDENTIFIER ;" ), tokens( doc, 9, spec ) );
        // neither a comment start nor the end marker inside a string literal counts
        assertEquals( List.of( "IDENTIFIER s", "OPERATOR =", "LITERAL_STRING_DOUBLE_QUOTE \"a // b @*/\"",
                "IDENTIFIER ;", "COMMENT_EOL // trailing" ), tokens( doc, 10, spec ) );
        assertEquals( List.of( "RESERVED_WORD new", "DATA_TYPE Counter" ), tokens( doc, 13, spec ).subList( 2, 4 ) );
    }

    @Test
    public void commentsInTheSpecificationSpanLines() throws Exception {
        RSyntaxDocument doc = document( new SpecTokenMaker(), CLASS_SOURCE );
        int spec = SpecTokenMaker.SPEC_LANGUAGE;
        assertEquals( List.of( "COMMENT_MULTILINE /* note" ), tokens( doc, 11, spec ) );
        assertEquals( SpecTokenMaker.INTERNAL_IN_SPEC_COMMENT, doc.getLastTokenTypeOnLine( 11 ) );
        assertEquals( List.of( "COMMENT_MULTILINE            more */", "DATA_TYPE int", "IDENTIFIER q", "IDENTIFIER ;" ),
                tokens( doc, 12, spec ) );
        assertEquals( SpecTokenMaker.INTERNAL_IN_SPEC, doc.getLastTokenTypeOnLine( 12 ) );
    }

    @Test
    public void endMarkerReturnsToJava() throws Exception {
        RSyntaxDocument doc = document( new SpecTokenMaker(), CLASS_SOURCE );
        assertEquals( List.of( "SEPARATOR }", "MARKUP_TAG_DELIMITER @*/" ), tokens( doc, 14, SpecTokenMaker.SPEC_LANGUAGE ) );
        assertEquals( List.of( "RESERVED_WORD void", "IDENTIFIER f", "SEPARATOR (", "SEPARATOR )", "SEPARATOR {",
                "SEPARATOR }" ), tokens( doc, 14, 0 ) );
        assertEquals( TokenTypes.NULL, doc.getLastTokenTypeOnLine( 14 ) );
    }

    @Test
    public void editingTheMarkerRehighlightsTheFollowingLines() throws Exception {
        RSyntaxDocument doc = document( new SpecTokenMaker(), CLASS_SOURCE );
        int markerAt = doc.getText( 0, doc.getLength() ).indexOf( "/*@" );
        doc.remove( markerAt + 2, 1 ); // "/*@" becomes "/*": the specification is an ordinary comment now
        assertEquals( List.of( "COMMENT_MULTILINE         double x, y;" ), tokens( doc, 2, 0 ) );
        doc.insertString( markerAt + 2, "@", null );
        assertEquals( "DATA_TYPE double", tokens( doc, 2, SpecTokenMaker.SPEC_LANGUAGE ).get( 0 ) );
    }

    @Test
    public void statementsAreHighlightedWithoutMarkers() throws Exception {
        RSyntaxDocument doc = document( new SpecTokenMaker.Statements(), String.join( "\n",
                "Adder adder;",
                "adder.x = 5; // set",
                "/* a",
                "   b */ -> adder.y;" ) );
        int spec = SpecTokenMaker.SPEC_LANGUAGE;
        assertEquals( List.of( "DATA_TYPE Adder", "IDENTIFIER adder", "IDENTIFIER ;" ), tokens( doc, 0, spec ) );
        assertEquals( List.of( "IDENTIFIER adder", "IDENTIFIER .", "IDENTIFIER x", "OPERATOR =",
                "LITERAL_NUMBER_DECIMAL_INT 5", "IDENTIFIER ;", "COMMENT_EOL // set" ), tokens( doc, 1, spec ) );
        assertEquals( List.of( "COMMENT_MULTILINE    b */", "OPERATOR ->", "IDENTIFIER adder", "IDENTIFIER .",
                "IDENTIFIER y", "IDENTIFIER ;" ), tokens( doc, 3, spec ) );
    }

    @Test
    public void tokensCoverEveryLineExactly() throws Exception {
        for ( RSyntaxDocument doc : List.of( document( new SpecTokenMaker(), CLASS_SOURCE ),
                document( new SpecTokenMaker.Statements(), CLASS_SOURCE ) ) ) {
            String[] lines = CLASS_SOURCE.split( "\n", -1 );
            int lineStart = 0;
            for ( int line = 0; line < lines.length; line++ ) {
                StringBuilder text = new StringBuilder();
                int expectedOffset = lineStart;
                for ( Token t = doc.getTokenListForLine( line ); t != null && t.isPaintable(); t = t.getNextToken() ) {
                    assertEquals( expectedOffset, t.getOffset(), "token offset on line " + line );
                    text.append( t.getLexeme() );
                    expectedOffset += t.length();
                }
                assertEquals( lines[line], text.toString(), "tokens of line " + line );
                lineStart += lines[line].length() + 1;
            }
        }
    }

    private static RSyntaxDocument document( SpecTokenMaker tokenMaker, String text ) throws BadLocationException {
        RSyntaxDocument doc = new RSyntaxDocument( SyntaxConstants.SYNTAX_STYLE_NONE );
        doc.setSyntaxStyle( tokenMaker );
        doc.insertString( 0, text, null );
        return doc;
    }

    /** The non-whitespace tokens of a line in the given language, as "TYPE lexeme". */
    private static List<String> tokens( RSyntaxDocument doc, int line, int languageIndex ) {
        List<String> result = new ArrayList<>();
        for ( Token t = doc.getTokenListForLine( line ); t != null && t.isPaintable(); t = t.getNextToken() ) {
            if ( t.getLanguageIndex() == languageIndex && !t.isWhitespace() ) {
                result.add( TOKEN_TYPE_NAMES[t.getType()] + " " + t.getLexeme() );
            }
        }
        return result;
    }

    private static final String[] TOKEN_TYPE_NAMES = new String[TokenTypes.DEFAULT_NUM_TOKEN_TYPES];
    static {
        for ( java.lang.reflect.Field f : TokenTypes.class.getFields() ) {
            try {
                int value = f.getInt( null );
                if ( value >= 0 && value < TOKEN_TYPE_NAMES.length && TOKEN_TYPE_NAMES[value] == null
                        && !f.getName().equals( "DEFAULT_NUM_TOKEN_TYPES" ) ) {
                    TOKEN_TYPE_NAMES[value] = f.getName();
                }
            } catch ( IllegalAccessException e ) {
                throw new AssertionError( e );
            }
        }
    }
}
