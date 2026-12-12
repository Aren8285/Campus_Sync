package com.campussync.app.feature.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.activity.compose.LocalActivity
import androidx.compose.material3.OutlinedButton
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campussync.app.core.ui.components.ScreenHeader

@Composable
fun LoginScreen(
    onBack: () -> Unit,
    onForgotPassword: () -> Unit,
    onGoToSignUp: () -> Unit,
    viewModel: LoginViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    var choosingAccount by remember { mutableStateOf(false) }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            ScreenHeader(title = "Log in", onBack = onBack)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                OutlinedTextField(
                    value = state.email,
                    onValueChange = viewModel::onEmailChange,
                    label = { Text(text = "College email") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = state.password,
                    onValueChange = viewModel::onPasswordChange,
                    label = { Text(text = "Password") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                state.error?.let { error ->
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

                Button(
                    onClick = viewModel::login,
                    enabled = !state.isLoading && !choosingAccount,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = if (state.isLoading) "Logging in..." else "Log in")
                }

                OutlinedButton(
                    enabled = activity != null && !choosingAccount && !state.isLoading,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (activity != null && !choosingAccount) {
                            choosingAccount = true
                            scope.launch {
                                try {
                                    // Email/password-only Firebase configs omit this resource.
                                    val clientId = activity.resources.getIdentifier(
                                        "default_web_client_id", "string", activity.packageName
                                    )
                                    if (clientId == 0) {
                                        viewModel.showGoogleError("Google sign-in hasn't been configured for this app.")
                                        return@launch
                                    }
                                    val option = GetSignInWithGoogleOption.Builder(
                                        activity.getString(clientId)
                                    ).build()
                                    val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
                                    val result = CredentialManager.create(activity).getCredential(activity, request)
                                    val credential = result.credential as? CustomCredential
                                    if (credential?.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                                        val account = GoogleIdTokenCredential.createFrom(credential.data)
                                        viewModel.loginWithGoogle(account.id, account.idToken)
                                    } else {
                                        viewModel.showGoogleError("Choose a Google account to continue.")
                                    }
                                } catch (_: GetCredentialCancellationException) {
                                    // Dismissing the account picker leaves the login form available.
                                } catch (_: NoCredentialException) {
                                    viewModel.showGoogleError("Add your college Google account to this device and try again.")
                                } catch (error: Exception) {
                                    if (error is CancellationException) throw error
                                    viewModel.showGoogleError("Google sign-in is unavailable. Please try again.")
                                } finally {
                                    choosingAccount = false
                                }
                            }
                        }
                    }
                ) { Text("Sign in with Google") }

                TextButton(
                    onClick = onForgotPassword,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = "Forgot password?")
                }

                TextButton(
                    onClick = onGoToSignUp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(text = "New here? Create an account")
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
