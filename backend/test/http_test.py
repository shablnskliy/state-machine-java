"""Проверка настоящего HTTP API запущенного сервера. Python 3, без зависимостей.
Запуск: python backend/test/http_test.py http://127.0.0.1:8080
Загружает тестовые версии схемы, поэтому после проверки перезапустите сервер.
"""
import json
import sys
from concurrent.futures import ThreadPoolExecutor
from urllib.error import HTTPError
from urllib.request import Request, urlopen

base = sys.argv[1] if len(sys.argv) > 1 else 'http://127.0.0.1:8080'


def post(path, body=None):
    data = None if body is None else json.dumps(body).encode()
    request = Request(base + '/api' + path, data=data, method='POST',
                      headers={'Content-Type': 'application/json'})
    try:
        with urlopen(request, timeout=10) as response:
            return response.status, json.load(response)
    except HTTPError as error:
        return error.code, json.load(error)


def event(process, name):
    status, result = post('/processes/' + process['id'] + '/events', {'event': name})
    assert status == 200, result
    return result


with urlopen(base, timeout=10) as page:
    assert b'id="start"' in page.read()
with urlopen(base + '/config.js', timeout=10) as config:
    assert b"'/api'" in config.read()

status, old = post('/processes')
assert status == 201
assert not event(old, 'wrong')['accepted']
assert event(old, 'login')['process']['stateId'] == '2'
status, version = post('/schema', {'source': '1:login:3\n2:show:3\n2:logout:1\n3:show:3\n3:input:2\n3:logout:1'})
assert status == 200
assert event(old, 'show')['process']['stateId'] == '2'
_, fresh = post('/processes')
assert fresh['schemaVersion'] == version['schemaVersion']
assert event(fresh, 'login')['process']['stateId'] == '3'
assert event(fresh, 'input')['process']['stateId'] == '2'
assert post('/schema', {'source': 'invalid'})[0] == 400
assert post('/schema', {'source': ''})[0] == 400
assert post('/processes/missing/events', {'event': 'login'})[0] == 404
assert post('/schema', {'source': '1:flip:2\n2:flip:1'})[0] == 200
_, toggle = post('/processes')
with ThreadPoolExecutor(max_workers=8) as pool:
    results = list(pool.map(lambda _: event(toggle, 'flip'), range(200)))
assert all(r['accepted'] for r in results)
assert event(toggle, 'wrong')['process']['stateId'] == '1'
print('PASS: HTTP API, frontend files, old/new versions, errors, 200 concurrent requests')
