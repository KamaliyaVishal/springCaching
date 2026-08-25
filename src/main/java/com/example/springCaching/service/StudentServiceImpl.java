package com.example.springCaching.service;

import com.example.springCaching.dto.StudentRequest;
import com.example.springCaching.dto.StudentResponse;
import com.example.springCaching.entity.Student;
import com.example.springCaching.repository.StudentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class StudentServiceImpl implements StudentService {

    private final StudentRepository studentRepository;
    private final String CACHE_NAME = "StudentServiceCache";

    @Override
    @Cacheable(cacheNames = CACHE_NAME)
    public List<StudentResponse> getAllStudentsList() {
        return studentRepository.findAll().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Override
    @Cacheable(cacheNames = CACHE_NAME, key = "#id")
    public StudentResponse getStudentByID(Integer id) {
        Student student = studentRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Student not found with ID: " + id));
        return mapToResponse(student);
    }

    @Override
    @CachePut(cacheNames = CACHE_NAME, key = "#result.id")
    public StudentResponse createStudent(StudentRequest studentRequest) {
        Student student = new Student();
        student.setName(studentRequest.getName());
        student.setEmail(studentRequest.getEmail());

        Student savedStudent = studentRepository.save(student);
        return mapToResponse(savedStudent);
    }

    @Override
    @CachePut(cacheNames = CACHE_NAME, key = "#result.id")
    public StudentResponse updateStudent(Integer id, StudentRequest studentRequest) {
        Student student = studentRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Student not found with ID: " + id));

        student.setName(studentRequest.getName());
        student.setEmail(studentRequest.getEmail());

        Student updatedStudent = studentRepository.save(student);
        return mapToResponse(updatedStudent);
    }

    @Override
    @CacheEvict(cacheNames = CACHE_NAME, key = "#id")
    public void deleteStudent(Integer id) {
        Student student = studentRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Student not found with ID: " + id));

        studentRepository.delete(student);
    }

    private StudentResponse mapToResponse(Student student) {
        return new StudentResponse(
                student.getId(),
                student.getName(),
                student.getEmail()
        );
    }
}
