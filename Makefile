.PHONY: up down logs backend frontend check
up:
	docker compose -p knowflow-agent-dev up -d --build
down:
	docker compose -p knowflow-agent-dev stop
logs:
	docker compose -p knowflow-agent-dev logs -f backend-api
backend:
	cd backend && mvn spring-boot:run
frontend:
	cd frontend && npm ci && npm run dev
check:
	sh demo.sh
	python3 tools/test_bridge.py
	python3 tools/test_fixture.py
