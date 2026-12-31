import { AnimatePresence } from 'framer-motion'
import WebAuthnStep from '@/components/auth/WebAuthnStep'
import LoginFormStep from './auth/LoginFormStep'
import RegisterVerifyStep from './auth/RegisterVerifyStep'
import { PASO_VERIFICAR_CORREO } from './auth/reenvioVerificacion'
import TwoFaPickerStep from './auth/TwoFaPickerStep'
import TwoFaEmailOtpStep from './auth/TwoFaEmailOtpStep'
import TwoFaTotpStep from './auth/TwoFaTotpStep'
import { useLoginFlow } from './auth/useLoginFlow'
import LoginPageLayout from './auth/LoginPageLayout'
import { useClerkDisponible } from '@/components/auth/clerkDisponibleContext'

const TURNSTILE_SITE_KEY = import.meta.env.VITE_TURNSTILE_SITE_KEY

export default function LoginPage() {
  const flow = useLoginFlow()
  const clerkEnabled = useClerkDisponible()
  const {
    step, setStep, loading, correo, setCorreo, contrasena, setContrasena, tempToken,
    code2FA, setCode2FA, useRecovery, setUseRecovery, recoveryInput, setRecoveryInput,
    navigate, error, setError, needsVerification, needsPasswordReset,
    resendLoading, verifCooldown, refs2FA, turnstileRef, turnstileToken, setTurnstileToken,
    twoFaMethods, resendCooldown, handleLogin, handleResendVerification,
    codigoVerif, setCodigoVerif, abrirVerificacion, handleVerifyEmail, addItem, t,
    sendEmailOtp, handlePickMethod, handle2FA, handleEmailOtp, handleLoginSuccess,
  } = flow

  return (
    <LoginPageLayout flow={flow}>
      <AnimatePresence mode="wait">

        {step === 'login' && (
          <LoginFormStep
            key="login"
            correo={correo} setCorreo={setCorreo}
            contrasena={contrasena} setContrasena={setContrasena}
            error={error} needsVerification={needsVerification}
            needsPasswordReset={needsPasswordReset}
            resendLoading={resendLoading} verifCooldown={verifCooldown} loading={loading}
            turnstileToken={turnstileToken} turnstileRef={turnstileRef}
            turnstileSiteKey={TURNSTILE_SITE_KEY} clerkEnabled={clerkEnabled}
            setTurnstileToken={setTurnstileToken}
            onSubmit={handleLogin}
            onResendVerification={handleResendVerification}
            onIngresarCodigo={abrirVerificacion}
            onForgot={() => navigate('/recuperar-contrasena', { state: { correo } })}
          />
        )}

        {/* QA4-004: mismo paso de código que /registro; el código solo se manda con «Reenviar». */}
        {step === PASO_VERIFICAR_CORREO && (
          <RegisterVerifyStep
            key="verificar-correo"
            t={t}
            codigo={codigoVerif} setCodigo={setCodigoVerif}
            correoRegistro={correo.trim()}
            error={error} loading={loading || resendLoading}
            onVerify={handleVerifyEmail}
            onReenviar={() => { void handleResendVerification() }}
            onBack={() => { setError(''); setStep('login') }}
            showCartRecovery={false} recoveryCart={null} addItem={addItem}
            onCloseCart={() => {}} onDoneCart={() => {}}
          />
        )}

        {step === 'picker' && (
          <TwoFaPickerStep
            key="picker"
            methods={twoFaMethods}
            loading={loading}
            onPick={handlePickMethod}
          />
        )}

        {step === 'email-otp' && (
          <TwoFaEmailOtpStep
            key="email-otp"
            correo={correo}
            code2FA={code2FA} refs2FA={refs2FA} onCodeChange={setCode2FA}
            error={error} loading={loading} resendCooldown={resendCooldown}
            puedeApp={twoFaMethods.includes('TOTP')}
            onUsarApp={() => { setCode2FA(['', '', '', '', '', '']); setError(''); setStep('2fa') }}
            onSubmit={handleEmailOtp}
            onResend={() => { setCode2FA(['', '', '', '', '', '']); void sendEmailOtp() }}
          />
        )}

        {step === 'webauthn' && (
          <WebAuthnStep
            correo={correo}
            tempToken={tempToken}
            onSuccess={handleLoginSuccess}
            onError={(msg: string) => { setError(msg); setStep('login') }}
          />
        )}

        {step === '2fa' && (
          <TwoFaTotpStep
            key="2fa"
            correo={correo}
            puedeCorreo={twoFaMethods.includes('EMAIL_OTP')}
            onPedirCorreo={() => { setCode2FA(['', '', '', '', '', '']); void handlePickMethod('EMAIL_OTP') }}
            useRecovery={useRecovery}
            recoveryInput={recoveryInput} onRecoveryInput={setRecoveryInput}
            code2FA={code2FA} refs2FA={refs2FA} onCodeChange={setCode2FA}
            error={error} loading={loading}
            onSubmit={handle2FA}
            onToggleRecovery={() => { setUseRecovery(p => !p); setError(''); setRecoveryInput(''); setCode2FA(['', '', '', '', '', '']) }}
          />
        )}

      </AnimatePresence>
    </LoginPageLayout>
  )
}
