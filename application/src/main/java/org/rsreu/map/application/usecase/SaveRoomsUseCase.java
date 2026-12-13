package org.rsreu.map.application.usecase;

import org.rsreu.map.application.port.CampusStore;
import org.rsreu.map.domain.campus.Campus;
import org.rsreu.map.domain.campus.ObjectAttribute;
import org.rsreu.map.domain.campus.ObjectType;
import org.rsreu.map.domain.campus.Space;
import org.rsreu.map.domain.campus.SpaceEdit;

import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Применяет изменения редактора, проверяет итоговый кампус и сохраняет весь пакет вместе. */
public final class SaveRoomsUseCase {
    /**
     * Запрос редактора: исходный выбор, изменения и признак полной замены списка атрибутов.
     * Создаётся через {@code single()} или {@code bulk()}.
     */
    public record Request(List<Space> originals, SpaceEdit edit, boolean replaceAttributes) {
        public Request {
            originals = List.copyOf(originals);
            Objects.requireNonNull(edit);
            if (replaceAttributes && (originals.size() != 1 || edit.type() == null)) {
                throw new IllegalArgumentException("A single object edit requires an object type");
            }
        }

        /** Полностью заменяет редактируемые поля и атрибуты одного объекта. */
        public static Request single(Space original, String name, String description, ObjectType type,
                                     List<ObjectAttribute> attributes) {
            return new Request(List.of(original), new SpaceEdit(name, true, description, type, attributes, Set.of()), true);
        }

        /** Меняет только явно указанные поля и атрибуты выбранных объектов. */
        public static Request bulk(List<Space> originals, SpaceEdit edit) {
            return new Request(originals, edit, false);
        }
    }

    /** Сохранённый кампус для обновления интерфейса и сведения для сообщения об успехе. */
    public record Result(Campus campus, String path, int changedCount) { }

    private final CampusStore store;

    public SaveRoomsUseCase(CampusStore store) {
        this.store = Objects.requireNonNull(store);
    }

    /** Применяет запрос к выбранным объектам, включая ещё не зарегистрированные черновики. */
    public Result execute(Request request) throws IOException {
        List<Space> changes = request.originals().stream().map(original -> {
            Space base = request.replaceAttributes()
                ? original.withObjectDetails(original.displayName(), original.description(), original.objectType(), List.of())
                : original;
            return request.edit().applyTo(base);
        }).toList();
        return execute(changes);
    }

    /** Регистрирует и сохраняет подготовленные изменения; проверка предшествует обращению к записи. */
    public Result execute(List<Space> changes) throws IOException {
        if (changes.isEmpty()) throw new IllegalArgumentException("Cannot save an empty object selection");
        List<Space> registered = changes.stream().map(space -> new Space(space.id(), space.displayName(),
            space.floorId(), space.modelNodeName(), space.description(), true, space.objectType(), space.objectAttributes())).toList();
        Campus next = store.campus().withUpdatedSpaces(registered);
        String path = store.save(next);
        return new Result(store.campus(), path, changes.size());
    }
}
