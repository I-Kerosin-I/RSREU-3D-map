package org.rsreu.map.ui;

import java.nio.file.Path;
import java.util.function.Consumer;

/** Платформенный выбор файла манифеста с подтверждением замены данных. */
@FunctionalInterface
public interface ManifestFileDialog {
    enum Operation { IMPORT, EXPORT }

    /** После подтверждения передаёт путь в поток libGDX. При отмене обработчик не вызывается. */
    void choose(Operation operation, Consumer<Path> onSelected);
}
