package icupdater;

import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.concurrent.CountDownLatch;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.WindowConstants;

/**
 * The update window: a line of text, the patch notes of the release (when the site has them), a progress bar and one
 * button, which skips the update while it downloads and confirms the closing message afterwards. It opens only when
 * there is something to download, so a normal start shows nothing.
 */
final class SwingUi implements Ui {
    static final String TITLE = "InsaneCraft Reforged";

    private final String skipLabel;
    private JFrame frame;
    private JLabel label;
    private JProgressBar bar;
    private JButton button;
    private JScrollPane notesPane;
    private String notes;
    private volatile boolean cancelled;
    private volatile CountDownLatch acknowledged;

    private SwingUi(String skipLabel) {
        this.skipLabel = skipLabel;
    }

    /** The window, or the console when this machine has no screen. {@code skipLabel} null: no way to skip. */
    static Ui create(String skipLabel) {
        try {
            if (GraphicsEnvironment.isHeadless()) {
                return new Ui.Console();
            }
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            return new SwingUi(skipLabel);
        } catch (Throwable t) {
            return new Ui.Console();
        }
    }

    private void onEdt(Runnable r) {
        try {
            if (SwingUtilities.isEventDispatchThread()) {
                r.run();
            } else {
                SwingUtilities.invokeAndWait(r);
            }
        } catch (Exception e) {
            // a window that cannot be drawn must never stop the update
        }
    }

    private void pressed() {
        CountDownLatch latch = acknowledged;
        if (latch != null) {
            latch.countDown();
        } else if (skipLabel != null) {
            cancelled = true;
        }
    }

    private void open() {
        if (frame != null) {
            return;
        }
        frame = new JFrame(TITLE);
        label = new JLabel(" ");
        bar = new JProgressBar(0, 1000);
        bar.setIndeterminate(true);
        button = new JButton(skipLabel != null ? skipLabel : "OK");
        button.setVisible(skipLabel != null);
        button.addActionListener(new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                pressed();
            }
        });
        JTextArea area = new JTextArea();
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 12));
        area.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 8));
        notesPane = new JScrollPane(area);
        notesPane.setVisible(false);

        JPanel south = new JPanel(new BorderLayout(10, 0));
        south.add(bar, BorderLayout.CENTER);
        south.add(button, BorderLayout.EAST);
        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        panel.add(label, BorderLayout.NORTH);
        panel.add(notesPane, BorderLayout.CENTER);
        panel.add(south, BorderLayout.SOUTH);
        frame.setContentPane(panel);
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                pressed();
            }
        });
        layoutFrame();
        frame.setLocationRelativeTo(null);
        frame.setAlwaysOnTop(true);
        frame.setVisible(true);
    }

    /** Small without notes, tall enough to read with them; stays centred. */
    private void layoutFrame() {
        if (notes != null) {
            ((JTextArea) notesPane.getViewport().getView()).setText(notes);
            ((JTextArea) notesPane.getViewport().getView()).setCaretPosition(0);
            notesPane.setVisible(true);
        }
        boolean wasShown = frame.isVisible();
        frame.setSize(notes != null ? 620 : 480, notes != null ? 460 : 130);
        frame.validate();
        if (wasShown) {
            frame.setLocationRelativeTo(null);
        }
    }

    @Override
    public void status(final String text) {
        System.out.println("[icupdater] " + text);
        onEdt(new Runnable() {
            @Override
            public void run() {
                open();
                label.setText(text);
            }
        });
    }

    @Override
    public void progress(final long done, final long total) {
        onEdt(new Runnable() {
            @Override
            public void run() {
                open();
                bar.setIndeterminate(total <= 0);
                if (total > 0) {
                    bar.setValue((int) Math.min(1000L, done * 1000L / total));
                }
            }
        });
    }

    @Override
    public boolean cancelled() {
        return cancelled;
    }

    @Override
    public void notes(final String text) {
        onEdt(new Runnable() {
            @Override
            public void run() {
                notes = text;
                if (frame != null) {
                    layoutFrame();
                }
            }
        });
    }

    @Override
    public void message(final String text) {
        System.out.println("[icupdater] " + text);
        final CountDownLatch latch = new CountDownLatch(1);
        onEdt(new Runnable() {
            @Override
            public void run() {
                open();
                acknowledged = latch;
                label.setText("<html>" + text.replace("&", "&amp;").replace("<", "&lt;").replace("\n", "<br>") + "</html>");
                bar.setVisible(false);
                button.setText("OK");
                button.setVisible(true);
                if (notes == null) {
                    frame.setSize(480, 110 + 18 * text.split("\n").length);
                }
                frame.validate();
                frame.getRootPane().setDefaultButton(button);
                button.requestFocusInWindow();
            }
        });
        try {
            if (frame != null) {
                latch.await();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        acknowledged = null;
    }

    @Override
    public void close() {
        onEdt(new Runnable() {
            @Override
            public void run() {
                if (frame != null) {
                    frame.dispose();
                    frame = null;
                }
            }
        });
    }
}
