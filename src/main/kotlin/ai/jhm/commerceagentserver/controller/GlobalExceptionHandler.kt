package ai.jhm.commerceagentserver.controller

import ai.jhm.commerceagentserver.usage.ModelTimeoutException
import org.springframework.beans.TypeMismatchException
import org.springframework.dao.OptimisticLockingFailureException
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatusCode
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.MissingServletRequestParameterException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.context.request.WebRequest
import org.springframework.web.method.annotation.HandlerMethodValidationException
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler

data class ApiError(
    val status: Int,
    val code: String,
    val message: String,
    val fields: List<String> = emptyList(),
)

@RestControllerAdvice
class GlobalExceptionHandler : ResponseEntityExceptionHandler() {
    @ExceptionHandler(OptimisticLockingFailureException::class)
    fun conflict(ex: Exception, request: WebRequest): ResponseEntity<Any>? =
        handleExceptionInternal(ex, null, HttpHeaders(), HttpStatus.CONFLICT, request)

    @ExceptionHandler(ModelTimeoutException::class)
    fun modelTimeout(ex: ModelTimeoutException, request: WebRequest): ResponseEntity<Any>? =
        handleExceptionInternal(ex, null, HttpHeaders(), HttpStatus.GATEWAY_TIMEOUT, request)

    @ExceptionHandler(Exception::class)
    fun unexpected(ex: Exception, request: WebRequest): ResponseEntity<Any>? =
        handleExceptionInternal(ex, null, HttpHeaders(), HttpStatus.INTERNAL_SERVER_ERROR, request)

    override fun handleExceptionInternal(
        ex: Exception,
        body: Any?,
        headers: HttpHeaders,
        statusCode: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any>? {
        val status = statusCode.value()
        if (status == 504) {
            logger.warn("HTTP 504 모델 응답 시간 초과")
        } else if (statusCode.is5xxServerError) {
            logger.error("HTTP $status 처리 실패", ex)
        }
        val error = when (status) {
            400 -> badRequest(ex)
            404 -> ApiError(status, "NOT_FOUND", "요청한 정보를 찾을 수 없습니다.")
            405 -> ApiError(status, "METHOD_NOT_ALLOWED", "지원하지 않는 HTTP 메서드입니다.")
            409 -> ApiError(status, "CONFLICT", "동시에 처리된 요청이 있습니다. 다시 시도하세요.")
            415 -> ApiError(status, "UNSUPPORTED_MEDIA_TYPE", "지원하지 않는 요청 형식입니다.")
            429 -> ApiError(status, "RATE_LIMIT_EXCEEDED", "잠시 후 다시 요청해 주세요.")
            500 -> ApiError(status, "INTERNAL_SERVER_ERROR", "요청 처리 중 오류가 발생했습니다.")
            503 -> ApiError(status, "SERVICE_UNAVAILABLE", "상담 서비스를 일시적으로 사용할 수 없습니다.")
            504 -> ApiError(status, "MODEL_TIMEOUT", "모델 응답 시간이 초과되었습니다. 잠시 후 다시 시도해 주세요.")
            else -> ApiError(status, "HTTP_$status", "요청을 처리할 수 없습니다.")
        }
        return super.handleExceptionInternal(ex, error, headers, statusCode, request)
    }

    private fun badRequest(ex: Exception): ApiError {
        if (ex is HttpMessageNotReadableException) {
            return ApiError(400, "INVALID_BODY", "요청 본문의 형식과 필수 값을 확인하세요.")
        }
        val fields = when (ex) {
            is MethodArgumentNotValidException -> ex.bindingResult.fieldErrors.map { it.field }
            is HandlerMethodValidationException -> ex.parameterValidationResults.mapNotNull { it.methodParameter.parameterName }
            is MissingServletRequestParameterException -> listOf(ex.parameterName)
            is TypeMismatchException -> listOfNotNull(ex.propertyName)
            else -> emptyList()
        }
        return ApiError(400, "INVALID_REQUEST", "요청 값을 확인하세요.", fields.distinct())
    }
}
