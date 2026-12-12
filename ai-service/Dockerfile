FROM python:3.12-alpine3.24
WORKDIR /app
RUN apk upgrade --no-cache \
    && apk add --no-cache tesseract-ocr tesseract-ocr-data-eng tesseract-ocr-data-spa tesseract-ocr-data-osd font-dejavu \
    && mkdir -p /usr/share/fonts/truetype \
    && ln -s /usr/share/fonts/dejavu /usr/share/fonts/truetype/dejavu
RUN adduser -D -h /home/app app
COPY requirements.txt .
RUN python -m pip install --no-cache-dir --upgrade pip==26.3 \
    && python -m pip install --no-cache-dir -r requirements.txt
COPY app app
COPY tests tests
COPY evaluate_academic.py .
USER app
EXPOSE 8000
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8000"]
