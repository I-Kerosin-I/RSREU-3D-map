package org.rsreu.map.desktop;

import com.badlogic.gdx.Gdx;
import org.rsreu.map.ui.ManifestFileDialog;

import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.function.Consumer;

/** Диалоги Swing работают в своём потоке, не останавливая отрисовку карты. */
final class DesktopManifestFileDialog implements ManifestFileDialog {
    private JFileChooser chooser;
    private boolean open;

    @Override
    public void choose(Operation operation, Consumer<Path> onSelected) {
        var app = Gdx.app;
        SwingUtilities.invokeLater(() -> {
            if (open) return;
            open = true;
            try {
                if (chooser == null) chooser = createChooser();
                Path file = show(operation);
                if (file != null) app.postRunnable(() -> onSelected.accept(file));
            } catch (RuntimeException e) {
                app.error("ManifestFileDialog", "Failed to select a manifest file", e);
                JOptionPane.showMessageDialog(null, "Не удалось выбрать файл.", "Манифест", JOptionPane.ERROR_MESSAGE);
            } finally {
                open = false;
            }
        });
    }

    private static JFileChooser createChooser() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (ReflectiveOperationException | UnsupportedLookAndFeelException ignored) {
            // Если системная тема недоступна, оставляем стандартную тему Swing.
        }
        var chooser = new JFileChooser();
        chooser.setAcceptAllFileFilterUsed(false);
        chooser.setFileFilter(new FileNameExtensionFilter("Манифест (*.json)", "json"));
        return chooser;
    }

    private Path show(Operation operation) {
        boolean importing = operation == Operation.IMPORT;
        String title = importing ? "Импорт манифеста" : "Экспорт манифеста";
        String action = importing ? "Импортировать" : "Экспортировать";
        chooser.setDialogTitle(title);
        chooser.setSelectedFile(importing ? null : new File(chooser.getCurrentDirectory(), "manifest.json"));
        if (chooser.showDialog(null, action) != JFileChooser.APPROVE_OPTION) return null;

        Path file = chooser.getSelectedFile().toPath();
        if (importing) {
            String message = "Заменить текущий манифест данными из файла «" + file.getFileName()
                + "»?\nНесохранённые изменения в редакторе будут потеряны.";
            return confirm(title, message, action) ? file : null;
        }
        if (!file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json")) {
            file = file.resolveSibling(file.getFileName() + ".json");
        }
        if (Files.exists(file) && !confirm(title, "Заменить файл «" + file.getFileName() + "»?", "Заменить")) {
            return null;
        }
        return file;
    }

    private static boolean confirm(String title, String message, String action) {
        String cancel = "Отмена";
        return JOptionPane.showOptionDialog(null, message, title, JOptionPane.OK_CANCEL_OPTION,
            JOptionPane.WARNING_MESSAGE, null, new String[]{action, cancel}, cancel) == 0;
    }
}
