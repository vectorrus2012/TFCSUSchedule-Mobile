# Контракт мобильного API

Базовый адрес: `http://tfcsu.ru:8100/`.

Все методы — публичные GET-запросы. Формат даты: `YYYY-MM-DD`. Параметр
`date_to` включается в диапазон; сервер допускает максимум 31 день. Ошибки имеют
HTTP-код 400/404 и тело `{"error":"..."}`.

## Списки

### `GET /api/groups/`

Корневое поле `groups`. Элемент содержит `id`, `title`,
`form_of_education`, `form_of_education_label`, `course`, `faculty`,
`updated_at`.

### `GET /api/teachers/`

Корневое поле `teachers`. Элемент содержит `id`, `name`, `title`.

### `GET /api/auditoriums/`

Корневое поле `auditoriums`. Элемент содержит `id`, `building`, `number`.

## Расписание

- `/api/schedule/?group_id=ID&date_from=DATE&date_to=DATE`
- `/api/teacher_schedule/?teacher_id=ID&date_from=DATE&date_to=DATE`
- `/api/auditorium_schedule/?auditorium_id=ID&date_from=DATE&date_to=DATE`

Общие поля ответа: `date_from`, `date_to`, `days`. Для группы также приходит
`updated_at`, для преподавателя — `rules_mode` (`guest` для мобильного клиента).

Каждый день:

```json
{
  "date": "2026-12-07",
  "weekday": "Понедельник",
  "week_number": 1,
  "lessons": []
}
```

Общие поля занятия: `number` (строка, в том числе `2.5`), `time`, `discipline`,
`format`, `is_special`.

- Для группы: `teacher`, `teacher_title`, `auditorium`.
- Для преподавателя: `auditorium`, `groups`.
- Для аудитории: `teacher`, `teacher_title`, `groups`.

Клиенты допускают отсутствие необязательных полей и числовое либо строковое
значение `auditorium`.
