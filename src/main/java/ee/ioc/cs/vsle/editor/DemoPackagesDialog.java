package ee.ioc.cs.vsle.editor;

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

import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.net.ConnectException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpTimeoutException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.concurrent.ExecutionException;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.UIManager;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Asks for a folder and downloads the demo packages into it: offered on the
 * first start, and from Help > Download Demo Packages.
 */
final class DemoPackagesDialog extends JDialog {

    private static final long serialVersionUID = 1L;

    private static final Logger logger = LoggerFactory.getLogger( DemoPackagesDialog.class );

    private static final Color ERROR = new Color( 0xB0, 0x00, 0x20 );
    private static final int TEXT_WIDTH = 380;

    final JTextField folderField;
    final JButton changeButton = new JButton( "Change" );
    final JButton downloadButton = new JButton( "Download" );
    final JButton openButton = new JButton( "Open a Package" );
    final JButton closeButton;
    final JTextArea status = text( " " );

    private final URI source;
    private SwingWorker<DemoPackages.Result, Void> worker;
    private boolean downloading;

    /**
     * @param owner the Scheme Editor, or null
     * @param firstStart true when offered on the first start, false when
     *            opened from the menu
     * @param source where to download the packages from
     */
    DemoPackagesDialog( Frame owner, boolean firstStart, URI source ) {
        super( owner, firstStart ? "Welcome to CoCoViLa" : "Download Demo Packages", true );
        this.source = source;

        closeButton = new JButton( firstStart ? "Not now" : "Cancel" );
        folderField = new JTextField( Path.of( RuntimeProperties.getWorkFolder(), "packages" ).toString(), 30 );
        openButton.setVisible( false );
        status.setVisible( false );

        String text = firstStart
                ? "Download the demo packages from GitHub, to try CoCoViLa on ready-made examples? "
                        + "You can also do it later from Help → Download Demo Packages."
                : "Download the latest demo packages from GitHub. "
                        + "Files that are already in the folder are kept.";

        JPanel content = new JPanel( new GridBagLayout() );
        content.setBorder( BorderFactory.createEmptyBorder( 14, 14, 10, 14 ) );
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.gridwidth = 3;
        c.anchor = GridBagConstraints.WEST;
        c.insets = new Insets( 0, 0, 12, 0 );
        c.fill = GridBagConstraints.HORIZONTAL;
        content.add( text( text ), c );
        c.fill = GridBagConstraints.NONE;

        c.gridy = 1;
        c.gridwidth = 1;
        c.insets = new Insets( 0, 0, 0, 6 );
        content.add( new JLabel( "Folder:" ), c );
        c.gridx = 1;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        content.add( folderField, c );
        c.gridx = 2;
        c.weightx = 0;
        c.fill = GridBagConstraints.NONE;
        c.insets = new Insets( 0, 0, 0, 0 );
        content.add( changeButton, c );

        c.gridx = 0;
        c.gridy = 2;
        c.gridwidth = 3;
        c.insets = new Insets( 10, 0, 0, 0 );
        c.fill = GridBagConstraints.HORIZONTAL;
        content.add( status, c );
        c.fill = GridBagConstraints.NONE;

        JPanel buttons = new JPanel( new FlowLayout( FlowLayout.RIGHT, 6, 0 ) );
        buttons.add( closeButton );
        buttons.add( openButton );
        buttons.add( downloadButton );
        c.gridy = 3;
        c.anchor = GridBagConstraints.EAST;
        c.insets = new Insets( 14, 0, 0, 0 );
        content.add( buttons, c );

        setContentPane( content );
        getRootPane().setDefaultButton( downloadButton );

        changeButton.addActionListener( e -> chooseFolder() );
        downloadButton.addActionListener( e -> download() );
        openButton.addActionListener( e -> openAPackage() );
        closeButton.addActionListener( e -> dispose() );
        getRootPane().getInputMap( JComponent.WHEN_IN_FOCUSED_WINDOW )
                .put( KeyStroke.getKeyStroke( KeyEvent.VK_ESCAPE, 0 ), "close" );
        getRootPane().getActionMap().put( "close", new AbstractAction() {
            private static final long serialVersionUID = 1L;

            @Override
            public void actionPerformed( ActionEvent e ) {
                dispose();
            }
        } );
        setDefaultCloseOperation( DISPOSE_ON_CLOSE );
        addWindowListener( new WindowAdapter() {
            @Override
            public void windowClosed( WindowEvent e ) {
                if ( worker != null ) {
                    worker.cancel( true );
                }
            }
        } );

        pack();
        setResizable( false );
        setLocationRelativeTo( owner );
    }

    /**
     * Offers the demo packages on the first start.
     */
    static void offer( Frame owner ) {
        new DemoPackagesDialog( owner, true, DemoPackages.LATEST ).setVisible( true );
    }

    /**
     * Opens the dialog from the menu.
     */
    static void open( Frame owner ) {
        new DemoPackagesDialog( owner, false, DemoPackages.LATEST ).setVisible( true );
    }

    boolean isDownloading() {
        return downloading;
    }

    private void chooseFolder() {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileSelectionMode( JFileChooser.DIRECTORIES_ONLY );
        chooser.setDialogTitle( "Folder for the Demo Packages" );
        try {
            Path current = Path.of( folderField.getText().strip() );
            while ( current != null && !Files.isDirectory( current ) ) {
                current = current.getParent();
            }
            if ( current != null ) {
                chooser.setCurrentDirectory( current.toFile() );
            }
        } catch ( InvalidPathException e ) {
            // start from the default folder
        }
        if ( chooser.showDialog( this, "Choose" ) == JFileChooser.APPROVE_OPTION ) {
            folderField.setText( chooser.getSelectedFile().getAbsolutePath() );
        }
    }

    private void download() {
        String text = folderField.getText().strip();
        if ( text.isEmpty() ) {
            showStatus( "Choose a folder for the demo packages.", true );
            return;
        }
        Path folder;
        try {
            folder = Path.of( text ).toAbsolutePath();
        } catch ( InvalidPathException e ) {
            showStatus( "This is not a folder name: " + text, true );
            return;
        }

        downloading = true;
        setEditable( false );
        downloadButton.setText( "Downloading" );
        showStatus( "Downloading the demo packages from GitHub.", false );

        worker = new SwingWorker<>() {
            @Override
            protected DemoPackages.Result doInBackground() throws Exception {
                return DemoPackages.install( source, folder );
            }

            @Override
            protected void done() {
                downloading = false;
                if ( isCancelled() ) {
                    return;
                }
                try {
                    succeeded( folder, get() );
                } catch ( ExecutionException e ) {
                    failed( e.getCause() );
                } catch ( InterruptedException e ) {
                    Thread.currentThread().interrupt();
                }
            }
        };
        worker.execute();
    }

    private void succeeded( Path folder, DemoPackages.Result result ) {
        // Package > Load starts in the folder of the last path
        RuntimeProperties.setLastPath( folder.toString() + File.separator );

        String text = "The demo packages are in " + folder + ".";
        if ( result.kept() > 0 ) {
            text += " " + result.kept() + ( result.kept() == 1 ? " file was" : " files were" )
                    + " there already and " + ( result.kept() == 1 ? "is" : "are" ) + " kept as it was.";
        }
        showStatus( text, false );

        downloadButton.setVisible( false );
        openButton.setVisible( true );
        closeButton.setText( "Close" );
        getRootPane().setDefaultButton( openButton );
        pack();
    }

    private void failed( Throwable cause ) {
        logger.warn( "Cannot download the demo packages from " + source, cause );
        if ( cause instanceof ConnectException || cause instanceof UnknownHostException
                || cause instanceof HttpTimeoutException ) {
            showStatus( "GitHub cannot be reached. Check the internet connection and retry.", true );
        } else {
            String reason = cause.getMessage() != null ? cause.getMessage() : cause.getClass().getSimpleName();
            showStatus( "The download failed: " + reason, true );
        }
        downloadButton.setText( "Retry" );
        setEditable( true );
        pack();
    }

    private void openAPackage() {
        dispose();
        Editor editor = Editor.getInstance();
        if ( editor != null ) {
            SwingUtilities.invokeLater( () -> editor.getActionListener().actionPerformed(
                    new ActionEvent( editor, ActionEvent.ACTION_PERFORMED, Menu.LOAD ) ) );
        }
    }

    private void setEditable( boolean editable ) {
        folderField.setEnabled( editable );
        changeButton.setEnabled( editable );
        downloadButton.setEnabled( editable );
    }

    private void showStatus( String text, boolean error ) {
        status.setForeground( error ? ERROR : UIManager.getColor( "Label.foreground" ) );
        status.setText( text );
        status.setVisible( true );
        pack();
    }

    /**
     * @return text that wraps at the dialog's width, also within a long
     *         word such as a path, and looks like a label
     */
    private static JTextArea text( String value ) {
        JTextArea area = new JTextArea( value );
        area.setEditable( false );
        area.setFocusable( false );
        area.setOpaque( false );
        area.setBorder( null );
        area.setLineWrap( true );
        area.setWrapStyleWord( true );
        area.setFont( UIManager.getFont( "Label.font" ) );
        area.setForeground( UIManager.getColor( "Label.foreground" ) );
        // its preferred height is then the height at this width
        area.setSize( TEXT_WIDTH, Short.MAX_VALUE );
        return area;
    }
}
