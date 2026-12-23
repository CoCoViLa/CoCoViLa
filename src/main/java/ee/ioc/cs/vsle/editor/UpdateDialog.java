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


import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.net.ConnectException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpTimeoutException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;
import javax.swing.UIManager;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import ee.ioc.cs.vsle.editor.Updates.Version;
import ee.ioc.cs.vsle.util.SystemUtils;

/**
 * Tells about a newer release and downloads its installer: opened by the
 * daily check, and from Help > Check for Updates.
 */
final class UpdateDialog extends JDialog {

    private static final long serialVersionUID = 1L;

    private static final Logger logger = LoggerFactory.getLogger( UpdateDialog.class );

    private static final Color ERROR = new Color( 0xB0, 0x00, 0x20 );

    final JTextArea message = DemoPackagesDialog.text( " " );
    final JProgressBar progress = new JProgressBar();
    final JTextField command = new JTextField();
    final JButton closeButton = new JButton( "Close" );
    final JButton skipButton = new JButton( "Skip This Version" );
    final JButton pageButton = new JButton( "What's New" );
    final JButton actionButton = new JButton();

    private final transient URI releases;
    private final transient Consumer<Path> install;
    private transient SwingWorker<?, Integer> worker;
    private transient Runnable action;

    /**
     * @param install quits CoCoViLa and opens the installer
     */
    UpdateDialog( Editor owner, URI releases, Consumer<Path> install ) {
        super( owner, "CoCoViLa Updates", true );
        this.releases = releases;
        this.install = install;

        command.setEditable( false );
        JPanel details = new JPanel( new BorderLayout() );
        details.setBorder( BorderFactory.createEmptyBorder( 12, 0, 0, 0 ) );
        details.add( progress, BorderLayout.NORTH );
        details.add( command, BorderLayout.SOUTH );

        JPanel buttons = new JPanel( new FlowLayout( FlowLayout.RIGHT, 6, 0 ) );
        buttons.setBorder( BorderFactory.createEmptyBorder( 14, 0, 0, 0 ) );
        buttons.add( closeButton );
        buttons.add( skipButton );
        buttons.add( pageButton );
        buttons.add( actionButton );

        JPanel content = new JPanel( new BorderLayout() );
        content.setBorder( BorderFactory.createEmptyBorder( 14, 14, 10, 8 ) );
        content.add( message, BorderLayout.NORTH );
        content.add( details, BorderLayout.CENTER );
        content.add( buttons, BorderLayout.SOUTH );
        setContentPane( content );

        closeButton.addActionListener( e -> dispose() );
        actionButton.addActionListener( e -> action.run() );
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
        setResizable( false );
        show( " ", false );
    }

    /**
     * Looks for a newer release in the background, once a day, and opens the
     * dialog only if there is one.
     */
    static void checkDaily( Editor editor ) {
        Optional<Version> installed = Updates.installed();
        if ( installed.isEmpty() || !RuntimeProperties.isCheckForUpdates()
                || !Updates.isDue( RuntimeProperties.getLastUpdateCheck(), Instant.now() ) ) {
            return;
        }
        new SwingWorker<Optional<Version>, Void>() {
            @Override
            protected Optional<Version> doInBackground() throws Exception {
                return Updates.latest( Updates.RELEASES );
            }

            @Override
            protected void done() {
                try {
                    Optional<Version> latest = get();
                    RuntimeProperties.setLastUpdateCheck( Instant.now() );
                    if ( isNews( latest, installed.get(), RuntimeProperties.getSkippedUpdate() ) ) {
                        UpdateDialog dialog = new UpdateDialog( editor, Updates.RELEASES, editor::quitAndInstall );
                        dialog.offer( latest.get(), installed );
                        dialog.setVisible( true );
                    }
                } catch ( ExecutionException e ) {
                    // e.g. offline; the next start tries again
                    logger.info( "Cannot check for updates: {}", e.getCause().toString() );
                } catch ( InterruptedException e ) {
                    Thread.currentThread().interrupt();
                }
            }
        }.execute();
    }

    /**
     * Opens the dialog from the menu.
     */
    static void open( Editor editor ) {
        UpdateDialog dialog = new UpdateDialog( editor, Updates.RELEASES, editor::quitAndInstall );
        dialog.check( Updates.installed() );
        dialog.setVisible( true );
    }

    static boolean isNews( Optional<Version> latest, Version installed, String skipped ) {
        return latest.isPresent() && latest.get().compareTo( installed ) > 0
                && !latest.get().toString().equals( skipped );
    }

    /**
     * Looks for the latest release and tells what it found.
     */
    void check( Optional<Version> installed ) {
        show( "Looking for a newer version.", false );
        progress.setIndeterminate( true );
        progress.setVisible( true );
        pack();
        run( () -> Updates.latest( releases ), latest -> {
            RuntimeProperties.setLastUpdateCheck( Instant.now() );
            if ( latest.isPresent() && ( installed.isEmpty() || latest.get().compareTo( installed.get() ) > 0 ) ) {
                offer( latest.get(), installed );
            } else {
                show( installed.map( version -> "You have the latest version, " + version + "." )
                        .orElse( "There is no release with installers yet." ), false );
            }
        }, "Cannot check for updates", () -> check( installed ) );
    }

    /**
     * Offers the release.
     *
     * @param installed empty when CoCoViLa was not installed: it cannot be
     *            updated then, only installed
     */
    void offer( Version latest, Optional<Version> installed ) {
        Optional<String> installer = Updates.installerName( latest, System.getProperty( "os.name" ),
                System.getProperty( "os.arch" ) );
        show( "CoCoViLa " + latest + " is available. " + installed.map( version -> "You have " + version + "." )
                .orElse( "This copy was not installed with an installer." ), false );
        closeButton.setText( "Later" );
        for ( var listener : pageButton.getActionListeners() ) {
            pageButton.removeActionListener( listener );
        }
        pageButton.addActionListener( e -> SystemUtils.openInBrowser(
                Updates.page( releases, latest ).toString(), this ) );
        pageButton.setVisible( true );
        if ( installed.isPresent() ) {
            for ( var listener : skipButton.getActionListeners() ) {
                skipButton.removeActionListener( listener );
            }
            skipButton.addActionListener( e -> {
                RuntimeProperties.setSkippedUpdate( latest.toString() );
                dispose();
            } );
            skipButton.setVisible( true );
            installer.ifPresent( name -> setAction( "Download", () -> download( latest, name ) ) );
        }
        pack();
        setLocationRelativeTo( getOwner() );
    }

    private void download( Version version, String installer ) {
        show( "Downloading CoCoViLa " + version + ".", false );
        progress.setIndeterminate( false );
        progress.setValue( 0 );
        progress.setVisible( true );
        closeButton.setText( "Cancel" );
        pack();
        run( () -> Updates.download( releases, version, installer, this::publishPercent ),
                file -> downloaded( version, file ), "The download failed", () -> download( version, installer ) );
    }

    private void publishPercent( int percent ) {
        java.awt.EventQueue.invokeLater( () -> progress.setValue( percent ) );
    }

    private void downloaded( Version version, Path file ) {
        Optional<List<String>> open = Updates.openCommand( file );
        if ( open.isPresent() ) {
            show( "CoCoViLa " + version + " is ready to install. CoCoViLa quits and opens the installer. "
                    + ( file.toString().endsWith( ".dmg" )
                            ? "Drag CoCoViLa to Applications there and choose Replace. "
                            : "" )
                    + "Your tabs are back when you start CoCoViLa again.", false );
            closeButton.setText( "Later" );
            setAction( "Quit and Install", () -> {
                dispose();
                install.accept( file );
            } );
        } else {
            show( "CoCoViLa " + version + " is downloaded. Quit CoCoViLa and run this in a terminal to install it:",
                    false );
            command.setText( "sudo apt install " + file );
            command.setCaretPosition( 0 );
            command.setVisible( true );
            setAction( "Copy", () -> Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents( new StringSelection( command.getText() ), null ) );
        }
        pack();
    }

    private <T> void run( Callable<T> task, Consumer<T> then, String failure, Runnable retry ) {
        SwingWorker<T, Integer> current = new SwingWorker<>() {
            @Override
            protected T doInBackground() throws Exception {
                return task.call();
            }

            @Override
            protected void done() {
                if ( isCancelled() ) {
                    return;
                }
                try {
                    then.accept( get() );
                } catch ( ExecutionException e ) {
                    logger.warn( failure, e.getCause() );
                    show( failure + ". " + reason( e.getCause() ), true );
                    setAction( "Retry", retry );
                    pack();
                } catch ( InterruptedException e ) {
                    Thread.currentThread().interrupt();
                }
            }
        };
        worker = current;
        current.execute();
    }

    private static String reason( Throwable cause ) {
        if ( cause instanceof ConnectException || cause instanceof UnknownHostException
                || cause instanceof HttpTimeoutException ) {
            return "GitHub cannot be reached. Check the internet connection and retry.";
        }
        return cause.getMessage() != null ? cause.getMessage() + "." : cause.getClass().getSimpleName();
    }

    /**
     * Shows only the message and the Close button.
     */
    private void show( String text, boolean error ) {
        message.setForeground( error ? ERROR : UIManager.getColor( "Label.foreground" ) );
        message.setText( text );
        progress.setVisible( false );
        command.setVisible( false );
        skipButton.setVisible( false );
        pageButton.setVisible( false );
        actionButton.setVisible( false );
        closeButton.setText( "Close" );
        getRootPane().setDefaultButton( closeButton );
        pack();
        if ( !isVisible() ) {
            setLocationRelativeTo( getOwner() );
        }
    }

    private void setAction( String name, Runnable task ) {
        action = task;
        actionButton.setText( name );
        actionButton.setVisible( true );
        getRootPane().setDefaultButton( actionButton );
    }
}
