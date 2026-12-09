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

import org.antlr.v4.runtime.ANTLRInputStream;
import org.antlr.v4.runtime.CommonTokenStream;
import org.antlr.v4.runtime.ParserRuleContext;
import org.antlr.v4.runtime.tree.ParseTreeWalker;
import org.antlr.v4.runtime.tree.TerminalNode;

import ee.ioc.cs.vsle.parser.SpecificationLoader;
import ee.ioc.cs.vsle.parser.generated.SpecificationLanguageBaseListener;
import ee.ioc.cs.vsle.parser.generated.SpecificationLanguageLexer;
import ee.ioc.cs.vsle.parser.generated.SpecificationLanguageParser;
import ee.ioc.cs.vsle.synthesize.AnnotatedClass;
import ee.ioc.cs.vsle.synthesize.CodeGenerator;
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

    private SpecCompletions() {
    }

    /**
     * Whether {@code offset} is in specification text: inside a specification block (or
     * anywhere, for statements), and not inside a comment or a string.
     */
    public static boolean isInSpecification( String text, int offset, CodeEditor.Content content ) {
        int start;
        if ( content == CodeEditor.Content.SPEC_STATEMENTS ) {
            start = 0;
        } else {
            int marker = text.lastIndexOf( SpecTokenMaker.SPEC_START, offset - SpecTokenMaker.SPEC_START.length() );
            if ( marker < 0 ) {
                return false;
            }
            start = marker + SpecTokenMaker.SPEC_START.length();
        }
        // scan from the start of the specification to the offset for comments and strings
        int i = start;
        while ( i < offset ) {
            char c = text.charAt( i );
            char next = i + 1 < text.length() ? text.charAt( i + 1 ) : 0;
            if ( content == CodeEditor.Content.JAVA && text.startsWith( SpecTokenMaker.SPEC_END, i ) ) {
                return false; // the specification ended before the offset
            } else if ( c == '/' && next == '/' ) {
                int lineEnd = text.indexOf( '\n', i );
                if ( lineEnd < 0 || lineEnd >= offset ) {
                    return false;
                }
                i = lineEnd + 1;
            } else if ( c == '/' && next == '*' ) {
                int close = text.indexOf( "*/", i + 2 );
                if ( close < 0 || close + 2 > offset ) {
                    return false;
                }
                i = close + 2;
            } else if ( c == '"' || c == '\'' ) {
                int j = i + 1;
                while ( j < text.length() && text.charAt( j ) != c && text.charAt( j ) != '\n' ) {
                    j += text.charAt( j ) == '\\' ? 2 : 1;
                }
                if ( j >= offset ) {
                    return false;
                }
                i = j + 1;
            } else {
                i++;
            }
        }
        return true;
    }

    /**
     * The completions for the word that ends at {@code caret}, best first: those that start
     * with the part of the word already typed, ignoring case.
     *
     * @return empty if the caret is not in specification text
     */
    public static List<Item> at( String text, int caret, CodeEditor.Content content, SpecContext context ) {
        if ( !isInSpecification( text, caret, content ) ) {
            return List.of();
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

        SpecificationLoader loader = context != null ? context.newLoader() : null;
        // the word being typed is not a declaration: leave it out of the parse
        String parsed = text.substring( 0, pathStart ) + " ".repeat( caret - pathStart ) + text.substring( caret );
        Map<String, String> variables = variablesInScope( parsed, content, context, loader );

        List<Item> items = new ArrayList<>();
        if ( !path.isEmpty() ) {
            AnnotatedClass type = resolve( path.split( "\\." ), variables, loader );
            if ( type != null ) {
                for ( ClassField field : type.getFields() ) {
                    if ( isVariable( field ) ) {
                        add( items, typed, new Item( field.getName(), Kind.VARIABLE, typeOf( field ) ) );
                    }
                }
            }
            return items;
        }
        variables.forEach( ( name, type ) -> add( items, typed, new Item( name, Kind.VARIABLE, type ) ) );
        if ( context != null ) {
            for ( String type : context.getTypeNames() ) {
                add( items, typed, new Item( type, Kind.TYPE, "class" ) );
            }
        }
        for ( String type : SpecTokenMaker.PRIMITIVE_TYPES.stream().sorted().toArray( String[]::new ) ) {
            add( items, typed, new Item( type, Kind.TYPE, "primitive type" ) );
        }
        for ( String keyword : KEYWORDS ) {
            add( items, typed, new Item( keyword, Kind.KEYWORD, "keyword" ) );
        }
        return items;
    }

    private static void add( List<Item> items, String typed, Item item ) {
        if ( item.getName().toLowerCase( Locale.ROOT ).startsWith( typed ) && !items.contains( item ) ) {
            items.add( item );
        }
    }

    static String typeOf( ClassField field ) {
        return field.isAlias() ? "alias" : field.getType();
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

    /** The specification class reached by following a path of variable names, or null. */
    private static AnnotatedClass resolve( String[] path, Map<String, String> variables, SpecificationLoader loader ) {
        if ( loader == null ) {
            return null;
        }
        AnnotatedClass type = load( variables.get( path[0] ), loader );
        for ( int i = 1; i < path.length && type != null; i++ ) {
            ClassField field = type.getFieldByName( path[i] );
            type = field == null ? null : load( field.getType(), loader );
        }
        return type;
    }

    private static AnnotatedClass load( String typeName, SpecificationLoader loader ) {
        if ( typeName == null || SpecTokenMaker.PRIMITIVE_TYPES.contains( typeName ) || typeName.endsWith( "]" ) ) {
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
                putName( variables, ctx, "alias" );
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
