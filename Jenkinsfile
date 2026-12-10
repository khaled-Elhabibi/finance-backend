// Build the backend WAR, then deploy it to the app VM's Tomcat (FIN-6).
// Job: Pipeline from SCM, branch */main, "GitHub hook trigger for GITScm polling".
pipeline {
    agent any

    options {
        buildDiscarder(logRotator(numToKeepStr: '20', artifactNumToKeepStr: '5'))
        disableConcurrentBuilds()
        timeout(time: 30, unit: 'MINUTES')
    }

    triggers {
        githubPush()
    }

    environment {
        // App VM, reached over the VPC (private address, not routable from the internet).
        DEPLOY_HOST = '10.212.0.5'
        DEPLOY_USER = 'deploy'
        WAR         = 'target/finance-backend.war'
    }

    stages {
        stage('Tools') {
            steps {
                sh 'java -version && git --version'
            }
        }

        stage('Build and test') {
            steps {
                sh 'chmod +x mvnw && ./mvnw -B clean package'
            }
            post {
                always {
                    junit allowEmptyResults: true, testResults: 'target/surefire-reports/*.xml'
                }
            }
        }

        stage('Archive') {
            steps {
                archiveArtifacts artifacts: "${WAR}", fingerprint: true
            }
        }

        stage('Deploy') {
            when {
                expression { (env.GIT_BRANCH ?: '').endsWith('main') }
            }
            steps {
                sshagent(credentials: ['finance-deploy-ssh']) {
                    sh '''
                        set -eu
                        UPLOAD="/opt/tomcat/releases/finance-backend-${BUILD_NUMBER}.war"
                        SSH_OPTS="-o BatchMode=yes -o StrictHostKeyChecking=yes"
                        scp $SSH_OPTS "$WAR" "$DEPLOY_USER@$DEPLOY_HOST:$UPLOAD"
                        ssh $SSH_OPTS "$DEPLOY_USER@$DEPLOY_HOST" "bash -s -- $UPLOAD" < ops/deploy/remote-deploy.sh
                    '''
                }
            }
        }
    }

    post {
        success { echo "Build #${env.BUILD_NUMBER} OK (${env.GIT_COMMIT})" }
        failure { echo 'Build or deploy failed; see the stage logs above.' }
        always  { cleanWs() }
    }
}
