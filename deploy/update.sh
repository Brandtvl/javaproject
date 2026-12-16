#!/bin/bash
# Обновление сервиса на сервере после нового PR в main.
# Запуск: sudo bash /opt/journal/javaproject/deploy/update.sh
# Подробно: docs/DEPLOY.md

# Остановиться при первой ошибке
set -e

cd /opt/journal/javaproject

echo "1. Скачиваю новый код из GitHub..."
git pull

echo "2. Собираю jar (тесты тоже прогоняются)..."
mvn -q clean package

echo "3. Кладу новый jar на место..."
cp target/journal.jar /opt/journal/journal.jar

echo "4. Перезапускаю сервис..."
systemctl restart journal

# Даём Java время запуститься и проверяем
sleep 5
echo "5. Проверка:"
curl -s http://localhost:8765/api/health
echo
