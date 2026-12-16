async function getError(response) {
    if (response.ok) return null;
    try {
        const data = await response.json();
        return data.error || ('Ошибка ' + response.status);
    } catch (e) {
        return 'Ошибка ' + response.status;
    }
}

function showMessage(elementId, text, isError = true) {
    const el = document.getElementById(elementId);
    if (!el) return;
    el.textContent = text;
    el.className = 'message ' + (isError ? 'error' : 'success');
    setTimeout(() => { el.textContent = ''; el.className = 'message'; }, 5000);
}

async function checkHealth() {
    const el = document.getElementById('healthStatus');
    if (!el) return;
    try {
        const response = await fetch('/api/health');
        const data = await response.json();
        if (data.status === 'ok') {
            el.textContent = 'Сервер работает ✅';
            el.className = 'status-badge status-ok';
        }
    } catch (e) {
        el.textContent = 'Сервер недоступен ❌';
        el.className = 'status-badge status-wip';
    }
}

async function loadSubjects() {
    const select = document.getElementById('subjectSelect');
    if (!select) return;
    const response = await fetch('/api/subjects');
    const subjects = await response.json();
    select.innerHTML = '<option value="">-- Выберите предмет --</option>';
    for (const subject of subjects) {
        const option = document.createElement('option');
        option.value = subject.fgosName;
        option.textContent = subject.fgosName + (subject.otherName ? ` (${subject.otherName})` : '');
        select.appendChild(option);
    }
}

// Красная кнопка «Удалить», которая вызывает onDelete
function makeDeleteButton(onDelete) {
    const button = document.createElement('button');
    button.className = 'btn-danger';
    button.textContent = 'Удалить';
    button.addEventListener('click', onDelete);
    return button;
}

// Строка таблицы: ячейки с текстом и последняя ячейка с кнопкой
function makeRow(texts, button) {
    const tr = document.createElement('tr');
    for (const text of texts) {
        const td = document.createElement('td');
        td.textContent = text;
        tr.appendChild(td);
    }
    const td = document.createElement('td');
    td.appendChild(button);
    tr.appendChild(td);
    return tr;
}

async function loadTeachers() {
    const tbody = document.getElementById('teachersTableBody');
    if (!tbody) return;
    const response = await fetch('/api/teachers');
    const teachers = await response.json();
    tbody.innerHTML = '';
    for (const teacher of teachers) {
        // Кнопку делаем через addEventListener, а не onclick в тексте:
        // так ФИО с апострофом (Д'Артаньян) не ломает удаление
        const button = makeDeleteButton(() => deleteTeacher(teacher.fio, teacher.subject));
        tbody.appendChild(makeRow([teacher.fio, teacher.subject], button));
    }
}

async function deleteTeacher(fio, subject) {
    const url = `/api/teachers?fio=${encodeURIComponent(fio)}&subject=${encodeURIComponent(subject)}`;
    const response = await fetch(url, { method: 'DELETE' });
    const error = await getError(response);
    if (error) {
        alert(error);
    } else {
        loadTeachers(); // Обновить таблицу
    }
}

async function loadSubjectsTable() {
    const tbody = document.getElementById('subjectsTableBody');
    if (!tbody) return;
    const response = await fetch('/api/subjects');
    const subjects = await response.json();
    tbody.innerHTML = '';
    for (const subject of subjects) {
        const button = makeDeleteButton(() => deleteSubject(subject.fgosName));
        tbody.appendChild(makeRow([subject.fgosName, subject.otherName || '—'], button));
    }
}

async function deleteSubject(fgosName) {
    const url = `/api/subjects?fgosName=${encodeURIComponent(fgosName)}`;
    const response = await fetch(url, { method: 'DELETE' });
    const error = await getError(response);
    if (error) {
        alert(error);
    } else {
        loadSubjectsTable();
        loadSubjects();
    }
}

document.addEventListener('DOMContentLoaded', () => {
    checkHealth();

    if (document.getElementById('subjectsTableBody')) {
        loadSubjectsTable();
        loadTeachers();
        loadSubjects();
    }

    const subjectForm = document.getElementById('subjectForm');
    if (subjectForm) {
        subjectForm.addEventListener('submit', async (e) => {
            e.preventDefault();
            const fgosName = subjectForm.fgosName.value.trim();
            const otherName = subjectForm.otherName.value.trim();
            const response = await fetch('/api/subjects', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ fgosName, otherName })
            });
            const error = await getError(response);
            if (error) {
                showMessage('subjectMessage', error, true);
            } else {
                showMessage('subjectMessage', 'Предмет добавлен!', false);
                subjectForm.reset();
                loadSubjectsTable();
                loadSubjects();
            }
        });
    }

    const teacherForm = document.getElementById('teacherForm');
    if (teacherForm) {
        teacherForm.addEventListener('submit', async (e) => {
            e.preventDefault();
            const fio = teacherForm.fio.value.trim();
            const subject = teacherForm.subject.value;
            const response = await fetch('/api/teachers', {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify({ fio, subject })
            });
            const error = await getError(response);
            if (error) {
                showMessage('teacherMessage', error, true);
            } else {
                showMessage('teacherMessage', 'Преподаватель добавлен!', false);
                teacherForm.reset();
                loadTeachers();
            }
        });
    }
});