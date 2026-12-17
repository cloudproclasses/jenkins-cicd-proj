pipeline {
    agent any

    environment {
        EC2_HOST = 'YOUR_TARGET_EC2_PUBLIC_IP'
        EC2_USER = 'ubuntu'
        REMOTE_DIR = '/home/ubuntu/app'
        JAR_NAME = 'app.jar'
    }

    stages {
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
                        ssh -o StrictHostKeyChecking=no ${EC2_USER}@${EC2_HOST} "
                            pkill -f ${REMOTE_DIR}/${JAR_NAME} || true
                            nohup java -jar ${REMOTE_DIR}/${JAR_NAME} > ${REMOTE_DIR}/app.log 2>&1 < /dev/null &
                        "
                    '''
                }
            }
        }
    }
}
