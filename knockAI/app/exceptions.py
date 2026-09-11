"""AI provider 호출 실패 등 FastAPI 내부에서 사용하는 예외."""


class AIProviderError(Exception):
    """사용자에게 노출 가능한 메시지만 담는다. API 키나 내부 스택은 포함하지 않는다."""

    def __init__(self, public_message: str, status_code: int = 502):
        super().__init__(public_message)
        self.public_message = public_message
        self.status_code = status_code
