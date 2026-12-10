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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import javax.swing.text.Segment;

import org.antlr.v4.runtime.ANTLRInputStream;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.ParseTreeWalker;
import org.antlr.v4.runtime.tree.TerminalNode;
import org.fife.ui.rsyntaxtextarea.Token;
import org.fife.ui.rsyntaxtextarea.TokenTypes;

import ee.ioc.cs.vsle.parser.SpecificationLoader;
import ee.ioc.cs.vsle.parser.generated.SpecificationLanguageBaseListener;
import ee.ioc.cs.vsle.parser.generated.SpecificationLanguageLexer;
import ee.ioc.cs.vsle.parser.generated.SpecificationLanguageParser;
import ee.ioc.cs.vsle.synthesize.AnnotatedClass;
import ee.ioc.cs.vsle.synthesize.CodeGenerator;
import ee.ioc.cs.vsle.util.TypeUtil;
import ee.ioc.cs.vsle.vclass.AliasLength;
import ee.ioc.cs.vsle.vclass.ClassField;

/**
 * What can be typed at a place in a specification: after {@code obj.}, the variables of the
 * type of {@code obj} (following longer paths such as {@code a.b.} too); otherwise the
 * variables in scope, the types of the package and the keywords.
 */
public final class SpecCompletions {

    public enum Kind {
        VARIABLE, TYPE, KEYWORD
    }

    /** A word to offer, with what it is. */
    public static final class Item {

        private final String name;
        private final Kind kind;
        private final String detail;

        Item( String name, Kind kind, String detail ) {
            this.name = name;
            this.kind = kind;
            this.detail = detail;
        }

        public String getName() {
            return name;
        }

        public Kind getKind() {
            return kind;
        }

        /** The type of a variable, or what kind of type or word it is. */
        public String getDetail() {
            return detail;
        }

        @Override
        public boolean equals( Object o ) {
            if ( !( o instanceof Item ) ) {
                return false;
            }
            Item i = (Item) o;
            return name.equals( i.name ) && kind == i.kind && Objects.equals( detail, i.detail );
        }

        @Override
        public int hashCode() {
            return Objects.hash( name, kind, detail );
        }

        @Override
        public String toString() {
            return name + " (" + detail + ")";
        }
    }

    private static final List<String> KEYWORDS = List.of( "alias", "const", "static", "super", "void", "new" );

    /** The type of an alias variable, for completion: "alias" is a keyword, so no class has the name. */
    private static final String ALIAS = "alias";

    private SpecCompletions() {
    }

    /**
     * Whether {@code offset} is in specification text: inside a specification block (or
     * anywhere, for statements), and not inside a comment or a string. The text is read as the
     * editor highlights it, so a marker inside a Java string or comment, or inside a comment
     * in the specification, starts nothing.
     */
    public static boolean isInSpecification( String text, int offset, CodeEditor.Content content ) {
        Ending ending = readTo( text, offset, content );
        return ending.state == SpecTokenMaker.INTERNAL_IN_SPEC && ending.isInCode();
    }

    /**
     * Whether {@code offset} is in Java code: outside the specification blocks, and not inside
     * a comment, a string or a text block. Statements have no Java code.
     */
    public static boolean isInJavaCode( String text, int offset, CodeEditor.Content content ) {
        if ( content == CodeEditor.Content.SPEC_STATEMENTS ) {
            return false;
        }
        Ending ending = readTo( text, offset, content );
        // any other state is a construct that runs past the offset: a specification, a
        // multi-line comment, a text block
        return ending.state == TokenTypes.NULL && ending.isInCode();
    }

    /** How the text up to an offset ends, as the editor highlights it. */
    private static final class Ending {

        /** The state the text is left in, as at the end of a line. */
        final int state;
        /** The type of the last token before the offset on its line, or {@link TokenTypes#NULL} for none. */
        final int lastType;
        /** The text of that token. */
        final String lastText;

        Ending( int state, int lastType, String lastText ) {
            this.state = state;
            this.lastType = lastType;
            this.lastText = lastText;
        }

        /** Whether the offset is in code, given its state: not in a comment or string that runs to it. */
        boolean isInCode() {
            switch ( lastType ) {
            case TokenTypes.COMMENT_EOL:
            case TokenTypes.ERROR_STRING_DOUBLE: // a string with no closing quote, in Java code
            case TokenTypes.ERROR_CHAR:
                return false;
            case TokenTypes.LITERAL_STRING_DOUBLE_QUOTE:
            case TokenTypes.LITERAL_CHAR:
                return isClosed( lastText );
            default:
                return true;
            }
        }
    }

    private static Ending readTo( String text, int offset, CodeEditor.Content content ) {
        SpecTokenMaker tokenMaker = content == CodeEditor.Content.SPEC_STATEMENTS ? new SpecTokenMaker.Statements()
                : new SpecTokenMaker();
        char[] chars = text.toCharArray();
        int lineStart = text.lastIndexOf( '\n', offset - 1 ) + 1;
        int state = TokenTypes.NULL;
        for ( int start = 0; start < lineStart; ) {
            int end = text.indexOf( '\n', start );
            state = tokenMaker.getLastTokenTypeOnLine( new Segment( chars, start, end - start ), state );
            start = end + 1;
        }
        // read the caret's line as if it ended at the caret: the last token then tells whether
        // the caret is in code, or in a comment or string that runs to it
        Token last = null;
        int endState = TokenTypes.NULL;
        for ( Token t = tokenMaker.getTokenList( new Segment( chars, lineStart, offset - lineStart ), state, lineStart );
                t != null; t = t.getNextToken() ) {
            if ( t.isPaintable() ) {
                last = t;
            }
            endState = t.getType();
        }
        return last == null ? new Ending( endState, TokenTypes.NULL, "" )
                : new Ending( endState, last.getType(), last.getLexeme() );
    }

    /** Whether a string or character literal has its closing quote, as the token maker reads it. */
    private static boolean isClosed( String literal ) {
        char quote = literal.charAt( 0 );
        int i = 1;
        while ( i < literal.length() ) {
            char c = literal.charAt( i++ );
            if ( c == '\\' ) {
                i++;
            } else if ( c == quote ) {
                return i == literal.length();
            }
        }
        return false;
    }

    /**
     * The completions for the word that ends at {@code caret}, best first: those that start
     * with the part of the word already typed, ignoring case.
     *
     * @return empty if the caret is not in specification text
     */
    public static List<Item> at( String text, int caret, CodeEditor.Content content, SpecContext context ) {
        Request request = request( text, caret, content );
        return request == null ? List.of() : matching( candidates( request, context ), request );
    }

    /**
     * Where completion is asked for: the name being typed, and the names and dots before it.
     * What can be written there depends on the rest of the text, not on what has been typed.
     */
    static final class Request {

        private final String text;
        private final int caret;
        private final CodeEditor.Content content;
        private final int pathStart;
        private final String path;
        private final String typed;

        private Request( String text, int caret, CodeEditor.Content content, int pathStart, String path, String typed ) {
            this.text = text;
            this.caret = caret;
            this.content = content;
            this.pathStart = pathStart;
            this.path = path;
            this.typed = typed;
        }

        /** Whether the candidates are the same as for the other request. */
        boolean hasSameCandidates( Request other ) {
            int suffix = text.length() - caret;
            return other != null && content == other.content && path.equals( other.path )
                    && pathStart == other.pathStart && text.regionMatches( 0, other.text, 0, pathStart )
                    && suffix == other.text.length() - other.caret
                    && text.regionMatches( caret, other.text, other.caret, suffix );
        }
    }

    /** @return null if the caret is not in specification text */
    static Request request( String text, int caret, CodeEditor.Content content ) {
        if ( !isInSpecification( text, caret, content ) ) {
            return null;
        }
        int wordStart = caret;
        while ( wordStart > 0 && Character.isJavaIdentifierPart( text.charAt( wordStart - 1 ) ) ) {
            wordStart--;
        }
        String typed = text.substring( wordStart, caret ).toLowerCase( Locale.ROOT );
        int pathStart = wordStart;
        while ( pathStart > 0 && text.charAt( pathStart - 1 ) == '.' ) {
            int segmentStart = pathStart - 1;
            while ( segmentStart > 0 && Character.isJavaIdentifierPart( text.charAt( segmentStart - 1 ) ) ) {
                segmentStart--;
            }
            if ( segmentStart == pathStart - 1 ) {
                break; // ".." or a dot after something other than a name
            }
            pathStart = segmentStart;
        }
        String path = pathStart < wordStart ? text.substring( pathStart, wordStart - 1 ) : "";
        return new Request( text, caret, content, pathStart, path, typed );
    }

    /**
     * Everything that can be written at the place of the request, whatever has been typed of
     * it. May parse the text and load component specifications: slow for a large specification.
     */
    static List<Item> candidates( Request request, SpecContext context ) {
        String text = request.text;
        SpecificationLoader loader = context != null ? context.newLoader() : null;
        // the word being typed is not a declaration: leave it out of the parse
        String parsed = text.substring( 0, request.pathStart ) + " ".repeat( request.caret - request.pathStart )
                + text.substring( request.caret );
        Map<String, String> variables = variablesInScope( parsed, request.content, context, loader );

        List<Item> items = new ArrayList<>();
        if ( !request.path.isEmpty() ) {
            String type = typeOfPath( request.path.split( "\\." ), variables, loader );
            if ( ALIAS.equals( type ) ) {
                items.add( new Item( "length", Kind.VARIABLE, TypeUtil.TYPE_INT ) ); // the number of its variables
                return items;
            }
            AnnotatedClass spec = load( type, loader );
            if ( spec != null ) {
                for ( ClassField field : spec.getFields() ) {
                    if ( isVariable( field ) ) {
                        add( items, "", new Item( field.getName(), Kind.VARIABLE, typeOf( field ) ) );
                    }
                }
            }
            return items;
        }
        variables.forEach( ( name, type ) -> add( items, "", new Item( name, Kind.VARIABLE, type ) ) );
        if ( context != null ) {
            for ( String type : context.getTypeNames() ) {
                add( items, "", new Item( type, Kind.TYPE, "class" ) );
            }
        }
        for ( String type : SpecTokenMaker.PRIMITIVE_TYPES.stream().sorted().toArray( String[]::new ) ) {
            add( items, "", new Item( type, Kind.TYPE, "primitive type" ) );
        }
        for ( String keyword : KEYWORDS ) {
            add( items, "", new Item( keyword, Kind.KEYWORD, "keyword" ) );
        }
        return items;
    }

    /** The candidates that start with what has been typed, ignoring case. */
    static List<Item> matching( List<Item> candidates, Request request ) {
        List<Item> items = new ArrayList<>();
        for ( Item item : candidates ) {
            add( items, request.typed, item );
        }
        return items;
    }

    private static void add( List<Item> items, String typed, Item item ) {
        if ( item.getName().toLowerCase( Locale.ROOT ).startsWith( typed ) && !items.contains( item ) ) {
            items.add( item );
        }
    }

    static String typeOf( ClassField field ) {
        return field.isAlias() ? ALIAS : field.getType();
    }

    /**
     * Whether a field of a specification is a variable that can be written in one: not a
     * field the parser adds (the object's name, the length of an alias, written
     * {@code alias.length}), nor a nested variable that a package descriptor lists by its
     * dotted name.
     */
    static boolean isVariable( ClassField field ) {
        return !CodeGenerator.SPEC_OBJECT_NAME.equals( field.getName() ) && !( field instanceof AliasLength )
                && field.getName().indexOf( '.' ) < 0;
    }

    /**
     * The type of the variable reached by following a path of variable names through
     * specification classes, {@link #ALIAS} for an alias; null if the path leads nowhere known.
     */
    private static String typeOfPath( String[] path, Map<String, String> variables, SpecificationLoader loader ) {
        String type = variables.get( path[0] );
        for ( int i = 1; i < path.length && type != null; i++ ) {
            AnnotatedClass spec = load( type, loader );
            ClassField field = spec == null ? null : spec.getFieldByName( path[i] );
            type = field == null ? null : typeOf( field );
        }
        return type;
    }

    private static AnnotatedClass load( String typeName, SpecificationLoader loader ) {
        if ( loader == null || typeName == null || ALIAS.equals( typeName )
                || SpecTokenMaker.PRIMITIVE_TYPES.contains( typeName ) || typeName.endsWith( "]" ) ) {
            return null;
        }
        try {
            return loader.getSpecification( typeName );
        } catch ( RuntimeException | StackOverflowError e ) {
            return null; // not a specification class, or one with errors
        }
    }

    /**
     * The variables of the specification in the text, with their types: those the context
     * provides, those declared, and those inherited from the superclasses.
     */
    private static Map<String, String> variablesInScope( String text, CodeEditor.Content content, SpecContext context,
            SpecificationLoader loader ) {
        Map<String, String> variables = new LinkedHashMap<>();
        if ( context != null ) {
            variables.putAll( context.getVariables() );
        }
        String parsed = content == CodeEditor.Content.SPEC_STATEMENTS
                ? SpecChecker.STATEMENTS_PREFIX + text + "\n}@*/" : text;
        if ( !parsed.contains( SpecTokenMaker.SPEC_START ) ) {
            return variables;
        }
        SpecificationLanguageLexer lexer = new SpecificationLanguageLexer( new ANTLRInputStream( parsed ) );
        lexer.removeErrorListeners();
        SpecificationLanguageParser parser = new SpecificationLanguageParser( new CommonTokenStream( lexer ) );
        parser.removeErrorListeners(); // the text is being edited: take what can be parsed
        List<String> superTypes = new ArrayList<>();
        ParseTreeWalker.DEFAULT.walk( new SpecificationLanguageBaseListener() {
            @Override
            public void enterSuperMetaInterface( SpecificationLanguageParser.SuperMetaInterfaceContext ctx ) {
                ctx.classOrInterfaceType().forEach( t -> superTypes.add( t.getText() ) );
            }

            @Override
            public void enterVariableDeclaration( SpecificationLanguageParser.VariableDeclarationContext ctx ) {
                if ( ctx.type() == null ) {
                    return;
                }
                String type = ctx.type().getText();
                for ( SpecificationLanguageParser.VariableDeclaratorContext declarator : ctx.variableDeclarator() ) {
                    putName( variables, declarator, type );
                }
            }

            @Override
            public void enterAliasDeclaration( SpecificationLanguageParser.AliasDeclarationContext ctx ) {
                putName( variables, ctx, ALIAS );
            }
        }, parser.metaInterface() );

        for ( String superType : superTypes ) {
            AnnotatedClass superClass = load( superType, loader );
            if ( superClass != null ) {
                for ( ClassField field : superClass.getFields() ) {
                    if ( isVariable( field ) ) {
                        variables.putIfAbsent( field.getName(), typeOf( field ) );
                    }
                }
            }
        }
        return variables;
    }

    private static void putName( Map<String, String> variables, ParserRuleContext ctx, String type ) {
        TerminalNode name = ctx.getToken( SpecificationLanguageParser.Identifier, 0 );
        if ( name != null && name.getSymbol().getTokenIndex() >= 0 && !type.contains( "<" ) ) {
            variables.put( name.getText(), type );
        }
    }
}
