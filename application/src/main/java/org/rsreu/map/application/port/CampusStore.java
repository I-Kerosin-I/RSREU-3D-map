package org.rsreu.map.application.port;

import org.rsreu.map.domain.campus.Campus;

import java.io.IOException;

/** Хранилище редактора; формат данных и способ записи определяет реализация. */
public interface CampusStore {
    /** Последний успешно сохранённый или загруженный снимок. */
    Campus campus();

    /**
     * Сохраняет подготовленный снимок помещений и типов в существующих корпусах и этажах.
     * После успеха {@link #campus()} возвращает сохранённый снимок.
     * При ошибке исходные данные и текущий кампус остаются прежними.
     */
    String save(Campus campus) throws IOException;
}
