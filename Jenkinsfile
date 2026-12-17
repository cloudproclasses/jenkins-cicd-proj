pipeline {
    agent any
    
    tools {
        maven 'maven-3.9'
        jdk 'JDK 25'
    }

    environment {
        EC2_HOST = ''
        EC2_USER = 'ubuntu'
        REMOTE_DIR = '/home/ubuntu/app'
        JAR_NAME = 'app.jar'
    }

    stages {
        
        stage('Checkout') {
            steps {
                git branch: 'main',
                    url: 'https://github.com/cloudproclasses/jenkins-cicd-proj.git'
                    // credentialsId: 'github-creds'   // only if the repo is private
            }
        }

        stage('Build') {
            steps {
                sh 'mvn clean package -DskipTests'
            }
        }

        stage('Test') {
            steps {
                sh 'mvn test'
            }
        }

        stage('Deploy to EC2') {
            steps {
                sshagent(['ec2-app-ssh-key']) {
                    sh '''
                        scp -o StrictHostKeyChecking=no target/${JAR_NAME} ${EC2_USER}@${EC2_HOST}:${REMOTE_DIR}/${JAR_NAME}
                        ssh -o StrictHostKeyChecking=no ${EC2_USER}@${EC2_HOST} "pkill -f '[j]ava -jar ${REMOTE_DIR}/${JAR_NAME}' || true"
                        ssh -o StrictHostKeyChecking=no ${EC2_USER}@${EC2_HOST} "nohup java -jar ${REMOTE_DIR}/${JAR_NAME} > ${REMOTE_DIR}/app.log 2>&1 < /dev/null &"
                    '''
                }
            }
        }
    }
}
