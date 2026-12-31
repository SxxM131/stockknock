# ============================================
# StocKKnock AI (FastAPI) — Render / Docker
# Python 3.11 / FastAPI
# ============================================
# Render 설정 예:
#   Environment: Docker
#   Root Directory: knockAI
#   Dockerfile Path: ./Dockerfile
# ============================================

FROM python:3.11-slim
WORKDIR /app

RUN groupadd -r app && useradd -r -g app app

COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt

COPY app ./app
COPY tests ./tests
RUN python -m unittest discover -s tests

RUN chown -R app:app /app
USER app

# Render 가 주입하는 PORT 사용 (기본 8000)
ENV PORT=8000
EXPOSE 8000

# Spring Boot 내부 호출 전용. 0.0.0.0 에 바인딩한다.
CMD ["sh", "-c", "uvicorn app.main:app --host 0.0.0.0 --port ${PORT}"]
