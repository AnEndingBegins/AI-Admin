FROM python:3.12-slim
ENV PYTHONUNBUFFERED=1 PYTHONDONTWRITEBYTECODE=1
WORKDIR /app
RUN apt-get update && apt-get install -y --no-install-recommends libgomp1 \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --gid 10001 forecast && useradd --uid 10001 --gid forecast --no-create-home forecast \
    && install -d -o forecast -g forecast /app/data
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY forecast_service forecast_service
COPY config.yaml .
USER forecast
EXPOSE 8000
CMD ["python", "-m", "uvicorn", "forecast_service.api:app", "--host", "0.0.0.0", "--port", "8000", "--workers", "1", "--ws", "none"]
