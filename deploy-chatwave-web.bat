@echo off
echo === ChatWave Backend & Desktop Web Deployer ===
where firebase >nul 2>&1
if %errorlevel% neq 0 (
  echo Installing Firebase CLI...
  call npm install -g firebase-tools
)

echo 1) Signing into Firebase...
call firebase login

echo 2) Installing Cloud Functions dependencies...
pushd functions
call npm install
popd

echo 3) Deploying Cloud Functions, Web Companion Hosting & Storage rules...
call firebase deploy --only functions,hosting,storage --project gen-lang-client-0334424259

echo.
echo DONE! Open ChatWave Web Companion at:
echo https://gen-lang-client-0334424259.web.app
pause
