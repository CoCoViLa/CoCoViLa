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

import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.util.function.BiConsumer;

import javax.swing.event.HyperlinkEvent;
import javax.swing.text.BadLocationException;
import javax.swing.text.Document;
import javax.swing.text.Element;

import org.fife.ui.rsyntaxtextarea.LinkGenerator;
import org.fife.ui.rsyntaxtextarea.LinkGeneratorResult;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;

/**
 * Makes the names of the package's classes links while the platform's shortcut key is held:
 * Cmd on macOS, where Ctrl+click is a right click, and Ctrl elsewhere. That is the text
 * area's default, so it is left as it is.
 */
final class SpecLinkGenerator implements LinkGenerator {

    private SpecContext context;
    private final BiConsumer<File, Boolean> opener;
    private boolean shiftDown;
    private File ownSource; // canonical

    private SpecLinkGenerator( SpecContext context, BiConsumer<File, Boolean> opener ) {
        this.context = context;
        this.opener = opener;
    }

    /**
     * @param context the package whose classes are links, or null for none until
     *        {@link #setContext(SpecContext)}
     */
    static SpecLinkGenerator install( RSyntaxTextArea textArea, SpecContext context, BiConsumer<File, Boolean> opener ) {
        SpecLinkGenerator generator = new SpecLinkGenerator( context, opener );
        textArea.setLinkGenerator( generator );
        textArea.setHyperlinksEnabled( true );
        // the text area follows the link when the mouse is clicked, after it has been pressed
        textArea.addMouseListener( new MouseAdapter() {
            @Override
            public void mousePressed( MouseEvent e ) {
                generator.shiftDown = e.isShiftDown();
            }
        } );
        return generator;
    }

    void setContext( SpecContext context ) {
        this.context = context;
    }

    /** @param file the file the text is from, or null: its own class is not a link */
    void setOwnSource( File file ) {
        ownSource = file != null ? SpecContext.canonical( file ) : null;
    }

    @Override
    public LinkGeneratorResult isLinkAtOffset( RSyntaxTextArea textArea, int offs ) {
        Document doc = textArea.getDocument();
        Element line = doc.getDefaultRootElement().getElement( doc.getDefaultRootElement().getElementIndex( offs ) );
        String text;
        try {
            text = doc.getText( line.getStartOffset(), line.getEndOffset() - line.getStartOffset() );
        } catch ( BadLocationException e ) {
            return null;
        }
        int at = offs - line.getStartOffset();
        int start = at;
        while ( start > 0 && Character.isJavaIdentifierPart( text.charAt( start - 1 ) ) ) {
            start--;
        }
        int end = at;
        while ( end < text.length() && Character.isJavaIdentifierPart( text.charAt( end ) ) ) {
            end++;
        }
        if ( start == end || context == null ) {
            return null;
        }
        File source = context.getSourceFile( text.substring( start, end ) );
        if ( source == null || ownSource != null && SpecContext.canonical( source ).equals( ownSource ) ) {
            return null;
        }
        int sourceOffset = line.getStartOffset() + start;
        return new LinkGeneratorResult() {
            @Override
            public HyperlinkEvent execute() {
                opener.accept( source, shiftDown );
                return null;
            }

            @Override
            public int getSourceOffset() {
                return sourceOffset;
            }
        };
    }
}
