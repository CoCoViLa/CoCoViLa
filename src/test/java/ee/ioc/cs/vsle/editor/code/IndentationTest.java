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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import ee.ioc.cs.vsle.editor.code.CodeEditor.Content;

/** How texts are indented, and indenting them again by the nesting of their code. */
public class IndentationTest {

    private static final Indentation SPACES = new Indentation( true, 4, 4 );

    /** The text with lines {@code first} to {@code last} indented again. */
    private static String correct( String text, Indentation indentation, Content content, int first, int last ) {
        String[] lines = text.split( "\n", -1 );
        for ( Indentation.Change change : indentation.correct( text, first, last, content ) ) {
            lines[change.line] = change.whitespace + lines[change.line].substring( change.oldLength );
        }
        return String.join( "\n", lines );
    }

    private static String correct( String text, Indentation indentation, Content content ) {
        return correct( text, indentation, content, 0, text.split( "\n", -1 ).length - 1 );
    }

    /** Checks that {@code expected} comes out of its lines with no indentation, and stays as it is. */
    private static void assertIndents( String expected, Indentation indentation, Content content ) {
        String flat = expected.replaceAll( "(?m)^[ \t]+", "" );
        assertEquals( expected, correct( flat, indentation, content ), "from no indentation" );
        assertEquals( expected, correct( expected, indentation, content ), "already indented" );
    }

    private static void assertIndents( String expected ) {
        assertIndents( expected, SPACES, Content.JAVA );
    }

    @Test
    public void blocksAreALevelIn() {
        assertIndents( "public class A {\n"
                + "    int x;\n"
                + "\n"
                + "    void f(int a) {\n"
                + "        if (a > 0) {\n"
                + "            x = a;\n"
                + "        } else {\n"
                + "            x = -a;\n"
                + "        }\n"
                + "        try {\n"
                + "            g();\n"
                + "        } catch (Exception e) {\n"
                + "            x = 0;\n"
                + "        }\n"
                + "    }\n"
                + "}\n" );
    }

    @Test
    public void caseLabelsLineUpWithTheirSwitch() {
        assertIndents( "class A {\n"
                + "    void f() {\n"
                + "        switch (x) {\n"
                + "        case 1:\n"
                + "            y = 1;\n"
                + "            break;\n"
                + "        default:\n"
                + "            y = 0;\n"
                + "        }\n"
                + "        switch (z) {\n"
                + "        case 1 ->\n"
                + "            run();\n"
                + "        default -> {\n"
                + "            stop();\n"
                + "        }\n"
                + "        }\n"
                + "    }\n"
                + "}\n" );
    }

    @Test
    public void statementsGoOnTwoLevelsIn() {
        assertIndents( "class A {\n"
                + "    void f() {\n"
                + "        String s = builder\n"
                + "                .append(x)\n"
                + "                .toString();\n"
                + "        call(a,\n"
                + "                b);\n"
                + "        list.forEach(e -> {\n"
                + "            use(e);\n"
                + "        });\n"
                + "        long n = list.stream().filter(e -> {\n"
                + "            return e;\n"
                + "        })\n"
                + "                .count();\n"
                + "        int y = condition ?\n"
                + "                a :\n"
                + "                b;\n"
                + "        outer:\n"
                + "        for (;;) {\n"
                + "            break outer;\n"
                + "        }\n"
                + "        int[] v = {\n"
                + "            1,\n"
                + "            2\n"
                + "        };\n"
                + "    }\n"
                + "\n"
                + "    @Override\n"
                + "    public String toString() {\n"
                + "        return \"\";\n"
                + "    }\n"
                + "\n"
                + "    void g(int a,\n"
                + "            int b) {\n"
                + "        h();\n"
                + "    }\n"
                + "}\n" );
    }

    @Test
    public void bodiesWithoutBracesAreALevelIn() {
        assertIndents( "class A {\n"
                + "    void f() {\n"
                + "        if (a)\n"
                + "            b();\n"
                + "        else\n"
                + "            c();\n"
                + "        if (a\n"
                + "                || b)\n"
                + "            d();\n"
                + "        while (x)\n"
                + "            if (y)\n"
                + "                z();\n"
                + "        if (ready) run(); else\n"
                + "            waitForReady();\n"
                + "        do\n"
                + "            step();\n"
                + "        while (more);\n"
                + "        if (ready)\n"
                + "            do\n"
                + "                while (busy) wait();\n"
                + "            while (more);\n"
                + "        do {\n"
                + "            step();\n"
                + "        } while (more);\n"
                + "        do\n"
                + "            while (busy);\n"
                + "        while (more);\n"
                + "        do while (busy); while (more);\n"
                + "        if (ready)\n"
                + "            do\n"
                + "                step();\n"
                + "            while (more\n"
                + "                    && ok);\n"
                + "        while (true)\n"
                + "            step();\n"
                + "        for (;;)\n"
                + "            try {\n"
                + "                w();\n"
                + "            }\n"
                + "            catch (Exception e) {\n"
                + "                v();\n"
                + "            }\n"
                + "            finally {\n"
                + "                u();\n"
                + "            }\n"
                + "        for (;;)\n"
                + "            try {\n"
                + "                w();\n"
                + "            } finally {\n"
                + "                v();\n"
                + "            }\n"
                + "        done();\n"
                + "    }\n"
                + "}\n" );
    }

    @Test
    public void aDeclarationAfterItsAnnotationsIsNotAContinuation() {
        assertIndents( "class A {\n"
                + "    @SuppressWarnings(\n"
                + "            \"unchecked\")\n"
                + "    void f() {\n"
                + "    }\n"
                + "\n"
                + "    @Deprecated @SuppressWarnings(value = \"x\")\n"
                + "    void g() {\n"
                + "    }\n"
                + "\n"
                + "    @Deprecated @Override\n"
                + "    public String toString() {\n"
                + "        return \"\";\n"
                + "    }\n"
                + "}\n" );
    }

    @Test
    public void bracesOnLinesOfTheirOwnLineUpWithTheirStatement() {
        assertIndents( "class A\n"
                + "{\n"
                + "    void f()\n"
                + "    {\n"
                + "        if (a)\n"
                + "            while (b)\n"
                + "            {\n"
                + "                x();\n"
                + "            }\n"
                + "        else\n"
                + "        {\n"
                + "            y();\n"
                + "        }\n"
                + "        if (c\n"
                + "                || d)\n"
                + "        {\n"
                + "            z();\n"
                + "        }\n"
                + "    }\n"
                + "}\n" );
    }

    /** As Java takes it: with the nearest {@code if} before it that has no {@code else}. */
    @Test
    public void elseLinesUpWithItsIf() {
        assertIndents( "class A {\n"
                + "    void f() {\n"
                + "        if (a)\n"
                + "            if (b)\n"
                + "                x();\n"
                + "            else\n"
                + "                y();\n"
                + "        else\n"
                + "            z();\n"
                + "        if (c)\n"
                + "            if (d) e(); else g();\n"
                + "        else\n"
                + "            h();\n"
                + "        if (k) {\n"
                + "            if (l)\n"
                + "                m();\n"
                + "        }\n"
                + "        else if (n)\n"
                + "            o();\n"
                + "        else\n"
                + "            p();\n"
                + "        if (q) {\n"
                + "            r();\n"
                + "        } else if (s)\n"
                + "            t();\n"
                + "        else\n"
                + "            u();\n"
                + "    }\n"
                + "}\n" );
    }

    /** How far in the lines of a text block are, its closing quotes too, is part of the string. */
    @Test
    public void linesInTextBlocksStayAsTheyAre() {
        String text = "class A {\n"
                + "String s = \"\"\"\n"
                + "  kept {\n"
                + "        as is\n"
                + "\"\"\";\n"
                + "  String t = \"\"\"\n"
                + "      also\n"
                + "    \"\"\";\n"
                + "int y;\n"
                + "}\n";
        assertEquals( "class A {\n"
                + "    String s = \"\"\"\n"
                + "  kept {\n"
                + "        as is\n"
                + "\"\"\";\n"
                + "    String t = \"\"\"\n"
                + "      also\n"
                + "    \"\"\";\n"
                + "    int y;\n"
                + "}\n", correct( text, SPACES, Content.JAVA ) );
    }

    @Test
    public void bracketsInCommentsAndStringsDoNotCount() {
        assertIndents( "/*\n"
                + " * {\n"
                + " */\n"
                + "class A {\n"
                + "    /**\n"
                + "     * Doc { not a block\n"
                + "     */\n"
                + "    String s = \"{\";\n"
                + "    char c = '}';\n"
                + "    int x; // trailing {\n"
                + "}\n" );
    }

    @Test
    public void aCommentBeforeABodyLinesUpWithIt() {
        assertEquals( "class A {\n"
                + "    void f() {\n"
                + "        if (ready)\n"
                + "            // why\n"
                + "            run();\n"
                + "    }\n"
                + "}\n", correct( "class A {\n"
                        + "    void f() {\n"
                        + "        if (ready)\n"
                        + "  // why\n"
                        + "run();\n"
                        + "    }\n"
                        + "}\n", SPACES, Content.JAVA ) );
    }

    /** The comment places the line, and the code after its end counts as code. */
    @Test
    public void codeAfterTheEndOfACommentCounts() {
        assertIndents( "class A {\n"
                + "    /**\n"
                + "     * Doc */ void f() {\n"
                + "        run();\n"
                + "    }\n"
                + "    int x;\n"
                + "}\n" );
    }

    @Test
    public void aBlockOpenedInABlockOnTheSameLineIsALevelFurtherIn() {
        assertIndents( "class A {\n"
                + "    void f() { if (ok) {\n"
                + "            run();\n"
                + "        }\n"
                + "    }\n"
                + "    void g() {\n"
                + "        list.forEach(e -> { if (e) {\n"
                + "                use(e);\n"
                + "            }\n"
                + "        });\n"
                + "    }\n"
                + "}\n" );
    }

    /** Ctrl+/ comments a line out in the first column: such a line stays there. */
    @Test
    public void lineCommentsInTheFirstColumnStayThere() {
        String text = "class A {\n"
                + "// int old;\n"
                + "  // a note\n"
                + "int x;\n"
                + "}\n";
        assertEquals( "class A {\n"
                + "// int old;\n"
                + "    // a note\n"
                + "    int x;\n"
                + "}\n", correct( text, SPACES, Content.JAVA ) );
    }

    @Test
    public void specificationStatementsAreALevelIn() {
        String text = "public class Example {\n"
                + "    /*@ specification Example {\n"
                + "        Wheel wheel_1, wheel_2;\n"
                + "      alias (double) allT = (*.T);\n"
                + "allT.length, T -> allT {setT};\n"
                + "        a, b,\n"
                + "c -> d {m};\n"
                + "  }@*/\n"
                + "}\n";
        assertEquals( "public class Example {\n"
                + "    /*@ specification Example {\n"
                + "        Wheel wheel_1, wheel_2;\n"
                + "        alias (double) allT = (*.T);\n"
                + "        allT.length, T -> allT {setT};\n"
                + "        a, b,\n"
                + "                c -> d {m};\n"
                + "    }@*/\n"
                + "}\n", correct( text, SPACES, Content.JAVA ) );
    }

    /** Packages write the statements of a specification level with it, a level in or further. */
    @Test
    public void specificationStatementsStayAsFarInAsTheFirst() {
        assertEquals( "class A {\n"
                + "    /*@ specification A {\n"
                + "    int x;\n"
                + "    int y;\n"
                + "    }@*/\n"
                + "}\n", correct( "class A {\n"
                        + "    /*@ specification A {\n"
                        + "    int x;\n"
                        + "        int y;\n"
                        + "    }@*/\n"
                        + "}\n", SPACES, Content.JAVA ) );
        assertEquals( "class A {\n"
                + "\t/*@ specification A {\n"
                + "\t\t\tint x;\n"
                + "\t\t\tint y;\n"
                + "\t}@*/\n"
                + "}\n", correct( "class A {\n"
                        + "\t/*@ specification A {\n"
                        + "\t\t\tint x;\n"
                        + "\t\tint y;\n"
                        + "\t\t}@*/\n"
                        + "}\n", Indentation.DEFAULT, Content.JAVA ) );
        assertEquals( "class A {\n"
                + "    /*@\n"
                + "        specification A {\n"
                + "            int x;\n"
                + "        }@*/\n"
                + "}\n", correct( "class A {\n"
                        + "    /*@\n"
                        + "        specification A {\n"
                        + "            int x;\n"
                        + "    }@*/\n"
                        + "}\n", SPACES, Content.JAVA ) );
    }

    @Test
    public void statementsOfAnExtendedSpecificationStartInTheFirstColumn() {
        assertEquals( "int x, y;\n"
                + "alias a = (x, y);\n"
                + "x -> y {m};\n", correct( "  int x, y;\n"
                        + "\talias a = (x, y);\n"
                        + "        x -> y {m};\n", SPACES, Content.SPEC_STATEMENTS ) );
    }

    /** The lines above the range are taken as they are, and the range fits in with them. */
    @Test
    public void onlyTheRangeChangesAndFitsInWithTheLinesAbove() {
        String text = "class A {\n"
                + "      void f() {\n"
                + "x = 1;\n"
                + "y = 2;\n"
                + "  }\n"
                + "}\n";
        assertEquals( "class A {\n"
                + "      void f() {\n"
                + "          x = 1;\n"
                + "          y = 2;\n"
                + "  }\n"
                + "}\n", correct( text, SPACES, Content.JAVA, 2, 3 ) );
    }

    @Test
    public void tabsWhereTheTextHasTabs() {
        assertIndents( "class A {\n"
                + "\t/**\n"
                + "\t * Doc\n"
                + "\t */\n"
                + "\tvoid f() {\n"
                + "\t\tg(a,\n"
                + "\t\t\t\tb);\n"
                + "\t}\n"
                + "}\n", Indentation.DEFAULT, Content.JAVA );
    }

    @Test
    public void aTextIsIndentedWithWhatMostOfItsLinesStartWith() {
        Indentation tabs = Indentation.of( "/*\n * License\n * text\n * more\n */\nclass A {\n\tint x;\n\tint y;\n}\n" );
        assertFalse( tabs.usesSpaces(), "a comment going on starts with a space in any text" );
        assertEquals( 4, tabs.getTabSize() );

        Indentation four = Indentation.of( "class A {\n    void f() {\n        x();\n    }\n}\n" );
        assertTrue( four.usesSpaces() );
        assertEquals( 4, four.getWidth() );
        assertEquals( 4, four.getTabSize() );

        Indentation three = Indentation.of( "class A {\n   void f() {\n      x();\n   }\n}\n" );
        assertTrue( three.usesSpaces() );
        assertEquals( 3, three.getWidth() );
        assertEquals( 3, three.getTabSize(), "no tab shows any differently" );

        Indentation mixed = Indentation.of( "class A {\n   void f() {\n      x();\n\ty();\n      z();\n   }\n}\n" );
        assertTrue( mixed.usesSpaces() );
        assertEquals( 3, mixed.getWidth() );
        assertEquals( Indentation.DEFAULT_TAB_SIZE, mixed.getTabSize(), "tabs show as wide as before" );

        assertEquals( 4, Indentation.of( "class A {\n    /*@ specification A {\n      int x;\n    }@*/\n}\n" ).getWidth(),
                "a level as usual as another is four columns" );
        assertSame( Indentation.DEFAULT, Indentation.of( "int x;\n" ) );
    }
}
