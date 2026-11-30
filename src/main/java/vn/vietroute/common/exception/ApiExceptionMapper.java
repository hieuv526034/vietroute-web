package vn.vietroute.common.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;
import lombok.RequiredArgsConstructor;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import vn.vietroute.common.api_journal.filter.ApiJournalFilter.ApiJournalState;
import vn.vietroute.common.constant.ApplicationConstants.Http;
import vn.vietroute.common.constant.ApplicationConstants.Regex;
import vn.vietroute.common.constant.ErrorCode;
import vn.vietroute.common.constant.ValidationCode;
import vn.vietroute.common.web.filter.RequestTraceFilter;
import vn.vietroute.common.web.response.ApiResponses;
import vn.vietroute.common.web.response.ApiResult;
import vn.vietroute.common.web.response.FieldViolation;

/** Đổi exception thành HTTP/mã lỗi/key dịch; base API và MVC advice dùng cùng một quy tắc. */
@Component
@RequiredArgsConstructor
public class ApiExceptionMapper {

    private static final Logger LOG = Logger.getLogger(ApiExceptionMapper.class.getName());

    private final ApiResponses responses;

    /**
     * Lỗi nghiệp vụ giữ nguyên mã và tham số dịch; lỗi binding được chuyển thành danh sách field.
     * Exception chưa biết chỉ trả COM006, còn chi tiết được ghi phía server cùng traceId.
     * Không bắt Error của JVM và không trả exception.getMessage() cho client.
     */
    public <T> ApiResult<T> toResponse(Exception error, HttpServletRequest request) {
        ApiJournalState.failure(request, error);
        if (error instanceof BusinessException business) {
            return result(business.getErrorCode(), business.getArguments(), List.of(), request);
        }

        // @Valid chạy trước thân controller nên nhánh này cũng được gọi qua GlobalExceptionHandler.
        if (error instanceof BindException binding) {
            List<FieldViolation> fields = binding
                .getBindingResult()
                .getFieldErrors()
                .stream()
                .map(field -> violation(field.getField(), validationKey(field), request))
                .toList();
            return result(ErrorCode.VALIDATION_FAILED, new Object[0], fields, request);
        }

        if (error instanceof ConstraintViolationException constraint) {
            List<FieldViolation> fields = constraint
                .getConstraintViolations()
                .stream()
                .map(value -> violation(value.getPropertyPath().toString(), key(value.getMessageTemplate()), request))
                .toList();
            return result(ErrorCode.VALIDATION_FAILED, new Object[0], fields, request);
        }

        if (error instanceof HandlerMethodValidationException validation) {
            List<FieldViolation> fields = validation
                .getParameterValidationResults()
                .stream()
                .flatMap(parameter -> parameterViolations(parameter, request).stream())
                .toList();
            return result(
                ErrorCode.VALIDATION_FAILED,
                new Object[0],
                fields.isEmpty() ? List.of(violation("parameter", "validation.invalid", request)) : fields,
                request
            );
        }

        ErrorCode code = classify(error);
        if (code == ErrorCode.INTERNAL_ERROR) {
            LOG.log(Level.SEVERE, "Request failed traceId=" + RequestTraceFilter.ensure(request, null), error);
        }
        ApiResult<T> response = result(code, new Object[0], List.of(), request);
        // Giữ các header giao thức của MVC, đặc biệt Allow của HTTP 405 và Accept của HTTP 415.
        if (error instanceof ErrorResponse mvc && !mvc.getHeaders().isEmpty()) {
            HttpHeaders headers = new HttpHeaders();
            headers.putAll(response.getHeaders());
            headers.putAll(mvc.getHeaders());
            return new ApiResult<>(response.getBody(), headers, response.getStatusCode());
        }
        return response;
    }

    /** HTTP status phản ánh đúng loại lỗi; không dùng HTTP 200 cho phản hồi thất bại. */
    private ErrorCode classify(Exception error) {
        if (error instanceof OptimisticLockingFailureException) return ErrorCode.STALE_VERSION;
        if (error instanceof DataIntegrityViolationException) return ErrorCode.CONFLICT;
        if (error instanceof DataAccessException) return ErrorCode.DATABASE_UNAVAILABLE;
        if (error instanceof MaxUploadSizeExceededException) {
            return ErrorCode.PAYLOAD_TOO_LARGE;
        }
        if (error instanceof MultipartException) {
            return ErrorCode.INVALID_REQUEST;
        }
        if (error instanceof NoHandlerFoundException || error instanceof NoResourceFoundException) {
            return ErrorCode.NOT_FOUND;
        }
        if (
            error instanceof HttpMessageNotReadableException ||
            error instanceof ServletRequestBindingException ||
            error instanceof MethodArgumentTypeMismatchException
        ) {
            return ErrorCode.INVALID_REQUEST;
        }
        if (error instanceof AccessDeniedException) {
            return ErrorCode.ACCESS_DENIED;
        }
        if (error instanceof HttpRequestMethodNotSupportedException) {
            return ErrorCode.METHOD_NOT_ALLOWED;
        }
        if (error instanceof HttpMediaTypeNotSupportedException) {
            return ErrorCode.UNSUPPORTED_MEDIA;
        }
        if (error instanceof HttpMediaTypeNotAcceptableException) {
            return ErrorCode.NOT_ACCEPTABLE;
        }
        return ErrorCode.INTERNAL_ERROR;
    }

    /** Chỉ lấy message template của constraint, tuyệt đối không lấy giá trị bị từ chối như mật khẩu. */
    private String validationKey(FieldError field) {
        try {
            return key(field.unwrap(ConstraintViolation.class).getMessageTemplate());
        } catch (IllegalArgumentException ignored) {
            return springCodeKey(field.getCodes());
        }
    }

    private List<FieldViolation> parameterViolations(ParameterValidationResult parameter, HttpServletRequest request) {
        String name = parameter.getMethodParameter().getParameterName();
        String fieldName = name != null && !name.isBlank() ? name : "parameter";
        return parameter
            .getResolvableErrors()
            .stream()
            .map(resolvable -> violation(fieldName, resolvableKey(resolvable), request))
            .toList();
    }

    private String resolvableKey(MessageSourceResolvable resolvable) {
        if (resolvable instanceof FieldError fieldError) {
            return validationKey(fieldError);
        }
        String codeKey = springCodeKey(resolvable.getCodes());
        if (!"validation.invalid".equals(codeKey)) {
            return codeKey;
        }
        return key(resolvable.getDefaultMessage());
    }

    private static String springCodeKey(String[] codes) {
        if (codes == null) {
            return "validation.invalid";
        }
        for (String candidate : codes) {
            if (candidate == null) continue;
            if (candidate.startsWith("validation.")) {
                return candidate;
            }
            if (
                candidate.contains("NotBlank") ||
                candidate.contains("NotNull") ||
                candidate.contains("NotEmpty") ||
                "required".equals(candidate)
            ) {
                return "validation.required";
            }
        }
        return "validation.invalid";
    }

    private FieldViolation violation(String field, String key, HttpServletRequest request) {
        ValidationCode code = ValidationCode.fromKey(key);
        Locale locale = responses.locale(request);
        String messageKey = code.getMessageKey();
        String translated = responses.message(key, new Object[0], locale);
        if (code == ValidationCode.INVALID && key != null && key.startsWith("validation.") && !translated.equals(key)) {
            messageKey = key;
        } else {
            translated = responses.message(messageKey, new Object[0], locale);
        }
        return new FieldViolation(field, code.getCode(), messageKey, translated);
    }

    private static String key(String template) {
        if (template == null || !template.matches(Regex.MESSAGE_TEMPLATE)) {
            return "validation.invalid";
        }
        String inner = template.substring(1, template.length() - 1);
        if (
            "jakarta.validation.constraints.NotBlank.message".equals(inner) ||
            "jakarta.validation.constraints.NotNull.message".equals(inner) ||
            "jakarta.validation.constraints.NotEmpty.message".equals(inner)
        ) {
            return "validation.required";
        }
        return inner;
    }

    /** Phản hồi lỗi không được cache; locale và envelope giống lỗi từ filter bảo mật. */
    private <T> ApiResult<T> result(
        ErrorCode code,
        Object[] args,
        List<FieldViolation> fields,
        HttpServletRequest request
    ) {
        return ApiResult.from(
            ResponseEntity.status(code.getStatus())
                // Lỗi vẫn có envelope JSON kể cả khi client yêu cầu định dạng không hỗ trợ (HTTP 406).
                .contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.CONTENT_LANGUAGE, responses.locale(request).getLanguage())
                .header(HttpHeaders.CACHE_CONTROL, Http.NO_STORE)
                .body(responses.<T>error(code, args, fields, request))
        );
    }
}
