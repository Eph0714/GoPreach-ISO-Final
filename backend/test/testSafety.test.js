import test from 'node:test';
import assert from 'node:assert/strict';
import { underTest } from '../src/config.js';
import { MysqlStore } from '../src/mysqlStore.js';

test('tests never read the .env of the live server and never open a MySQL connection', async () => {
  assert.equal(underTest, true, 'node --test is recognised');
  await assert.rejects(
    MysqlStore.connect({ host: '127.0.0.1', port: 1, user: 'x', password: 'x', database: 'x' }),
    /Tests never connect to a MySQL database/,
  );
});
