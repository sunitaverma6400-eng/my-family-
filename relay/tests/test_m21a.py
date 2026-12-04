import json
from m21_platform import M21Store, collaborate, skills_catalog


def test_collaboration_plan_is_bounded_and_not_executed():
    result = collaborate('Review architecture, debug API, and prepare a research brief')
    assert result['mode'] == 'plan_only'
    assert result['execution_enabled'] is False
    assert result['requires_user_approval'] is True
    assert len(result['steps']) <= 4


def test_skill_catalog_never_enables_arbitrary_code():
    result = skills_catalog()
    assert result['arbitrary_code_execution'] is False
    assert result['count'] >= 4


def test_task_scheduler_create_update(tmp_path):
    store = M21Store(str(tmp_path / 'm21.sqlite3'))
    task = store.create_task('Prepare project release')
    assert task['status'] == 'open'
    updated = store.update_task(task['id'], 'done')
    assert updated['status'] == 'done'
    assert store.list_tasks('done')[0]['id'] == task['id']


def test_device_sync_revision_conflict(tmp_path):
    store = M21Store(str(tmp_path / 'm21.sqlite3'))
    first = store.put_sync('android-device-01', {'theme': 'dark'}, 0)
    assert first['revision'] == 1 and not first['conflict']
    conflict = store.put_sync('android-device-01', {'theme': 'light'}, 0)
    assert conflict['conflict'] is True and conflict['revision'] == 1
    state = store.get_sync('android-device-01')
    assert state['payload']['theme'] == 'dark'
